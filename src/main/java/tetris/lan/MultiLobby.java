package tetris.lan;

import java.awt.CardLayout;
import java.awt.event.KeyEvent;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import tetris.app.AppController;
import tetris.game.BattleMode;
import tetris.game.BattleRules;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.LanSnapshotCodec;
import tetris.game.MultiBattleRules;
import tetris.game.PlayerSession;
import tetris.game.PlayerSnapshot;
import tetris.settings.GameSettings;
import tetris.ui.MultiBattleScreen;
import tetris.ui.MultiLobbyScreen;
import tetris.ui.SwingKeyBindings;

/**
 * 여러 명(2~4명) P2P 대전. 방장(서버)이 모든 플레이어의 게임을 진행·판정하고 보드를 참가자에게 보낸다.
 * 참가자(클라이언트)는 키 입력만 방장에게 보내고 받은 보드를 그린다.
 *
 * <p>1:1 대전과 섞이지 않도록 다른 포트({@value #PORT})를 쓴다. 대전 중 나간 참가자는 탈락으로 처리하고,
 * 방장이 나가면 모든 참가자의 연결이 끊긴다.</p>
 */
public final class MultiLobby extends JPanel implements AutoCloseable {
    static final int PORT = 50556;

    private enum Message { ROOM, READY, START, INPUT, BOARD, RESULT, PING, PONG, REJECT }
    private enum Phase { IDLE, CONNECTING, ROOM, PLAYING }
    private interface Payload { void write(DataOutputStream out) throws IOException; }

    private static final String LOBBY_CARD = "lobby";
    private static final String BATTLE_CARD = "battle";
    private static final int NO_WINNER = 255;
    /** 보드 전송 간격(ms). 참가자마다 보드를 따로 보내므로 1:1보다 길게 잡아 전송 대기열이 넘치지 않게 한다. */
    private static final int REPORT_MILLIS = 50;

    private static final class Peer {
        final LanLink link;
        boolean ready;
        boolean gone;

        Peer(LanLink link) {
            this.link = link;
        }
    }

    private final AppController app;
    private final int port;
    private final MultiLobbyScreen lobbyScreen;
    private final MultiBattleScreen battleScreen = new MultiBattleScreen();
    private final CardLayout cards = new CardLayout();
    private final Timer timer = new Timer(20, event -> tick());

    private Phase phase = Phase.IDLE;
    private boolean host;
    private int generation;
    private BattleMode mode = BattleMode.NORMAL;
    private int round;

    // 방장
    private ServerSocket listener;
    private final List<Peer> peers = new ArrayList<>();
    private boolean hostReady;
    /** 준비 상태를 지울 때마다 올리는 대기실 번호. 이전 번호로 온 준비 신호는 무시한다. */
    private int roomVersion;
    private PlayerSession[] sessions = new PlayerSession[0];
    private boolean[] out = new boolean[0];
    private boolean[] changed = new boolean[0];
    private long[] nextDrop = new long[0];
    private final List<Integer> eliminated = new ArrayList<>();
    private long deadline;
    private long nextReport;
    private boolean dirty;

    // 참가자
    private Socket connectingSocket;
    private LanLink hostLink;
    private int me;
    private int count;
    private boolean[] readyFlags = new boolean[0];
    private boolean localReady;
    private long nextPing;
    private int slowPings;
    private boolean lagging;

    public MultiLobby(AppController app, Runnable onOneOnOne) {
        this(app, onOneOnOne, PORT);
    }

    MultiLobby(AppController app, Runnable onOneOnOne, int port) {
        this.app = Objects.requireNonNull(app);
        this.port = port;
        Objects.requireNonNull(onOneOnOne);
        setLayout(cards);
        setOpaque(false);
        lobbyScreen = new MultiLobbyScreen(() -> open(true), () -> open(false), this::changeMode,
                this::ready, () -> reset("연결을 닫았습니다.", false),
                () -> { close(); onOneOnOne.run(); },
                () -> { close(); app.showStartMenu(); });
        lobbyScreen.setHostAddresses(LanLobby.localAddresses());
        add(lobbyScreen, LOBBY_CARD);
        add(battleScreen, BATTLE_CARD);
        cards.show(this, LOBBY_CARD);
    }

    /** P2P 화면에서 이 화면으로 들어올 때 부른다. */
    public void showLobby() {
        if (phase == Phase.PLAYING) {
            cards.show(this, BATTLE_CARD);
            battleScreen.focusBoards();
            return;
        }
        cards.show(this, LOBBY_CARD);
        if (phase == Phase.IDLE) {
            lobbyScreen.showConnection(false);
            lobbyScreen.focusConnection();
        }
    }

    public boolean isIdle() {
        return phase == Phase.IDLE;
    }

    // ---------------------------------------------------------------- 연결

    private void open(boolean bind) {
        if (phase != Phase.IDLE) return;
        InetAddress address;
        try {
            address = LanLobby.ipv4(bind ? lobbyScreen.hostAddress() : lobbyScreen.remoteAddress());
            if (bind) listener = new ServerSocket();
            else connectingSocket = new Socket();
        } catch (IOException e) {
            lobbyScreen.showStatus(e.getMessage(), true);
            return;
        }
        int attempt = ++generation;
        host = bind;
        phase = Phase.CONNECTING;
        lobbyScreen.showConnection(true);
        lobbyScreen.showStatus(bind ? "방 여는 중…" : address.getHostAddress() + "의 방에 참가하는 중…", false);
        if (bind) openRoom(attempt, listener, address);
        else joinRoom(attempt, connectingSocket, address);
    }

    private void openRoom(int attempt, ServerSocket server, InetAddress address) {
        Thread.startVirtualThread(() -> {
            try {
                server.setReuseAddress(true);
                server.bind(new InetSocketAddress(address, port));
            } catch (IOException e) {
                onEvent(attempt, () -> reset("방을 열지 못했습니다. TCP " + port
                        + " 포트를 다른 프로그램이 쓰고 있는지 확인하세요.", true));
                return;
            }
            onEvent(attempt, () -> roomOpened(address, server.getLocalPort()));
            while (!server.isClosed()) {
                try {
                    LanLink link = LanLink.accept(server);
                    SwingUtilities.invokeLater(() -> {
                        if (attempt == generation) admit(link, attempt);
                        else link.close();
                    });
                } catch (IOException e) {
                    // 방을 닫으면 accept가 끝난다. 버전이 다른 접속은 무시하고 계속 기다린다.
                    if (server.isClosed()) return;
                }
            }
        });
    }

    private void roomOpened(InetAddress address, int localPort) {
        phase = Phase.ROOM;
        hostReady = false;
        me = 0;
        timer.start();
        refreshRoom();
        lobbyScreen.showStatus("방 대기 중 · " + address.getHostAddress() + " · TCP " + localPort
                + " · 참가자를 기다리는 중입니다.", false);
    }

    /** 새 참가자를 받는다. 방이 가득 찼거나 대전 중이면 거절한다. */
    private void admit(LanLink link, int attempt) {
        if (phase != Phase.ROOM || 1 + activePeers() >= MultiBattleRules.MAX_PLAYERS) {
            // 전송 스레드는 start 후에 돈다. 거절 메시지를 보낸 뒤 잠시 후 닫는다.
            link.start(data -> { }, error -> { });
            link.send(frame(Message.REJECT, out -> { }));
            Timer later = new Timer(500, event -> link.close());
            later.setRepeats(false);
            later.start();
            return;
        }
        Peer peer = new Peer(link);
        peers.add(peer);
        link.start(data -> onEvent(attempt, () -> receiveFromPeer(peer, data)),
                error -> onEvent(attempt, () -> peerLost(peer)));
        clearReady();
        refreshRoom();
        lobbyScreen.showStatus("참가자가 들어왔습니다. 모두 '게임 시작'을 누르면 시작합니다.", false);
    }

    private void joinRoom(int attempt, Socket socket, InetAddress address) {
        Thread.startVirtualThread(() -> {
            try {
                LanLink link = LanLink.connect(socket, address, port);
                SwingUtilities.invokeLater(() -> {
                    if (attempt != generation) {
                        link.close();
                        return;
                    }
                    hostLink = link;
                    connectingSocket = null;
                    phase = Phase.ROOM;
                    me = -1;
                    count = 0;
                    localReady = false;
                    link.start(data -> onEvent(attempt, () -> receiveFromHost(data)),
                            error -> onEvent(attempt, () -> reset("방장과의 연결이 끊겼습니다.", true)));
                    nextPing = System.nanoTime();
                    timer.start();
                    lobbyScreen.showStatus("방에 참가했습니다. 방 정보를 받는 중…", false);
                });
            } catch (IOException e) {
                onEvent(attempt, () -> reset("방에 참가하지 못했습니다. 방장이 방을 열었는지, 같은 네트워크인지, "
                        + "방장 PC 방화벽에서 Java(TCP " + port + ")를 허용했는지 확인하세요.", true));
            }
        });
    }

    private void onEvent(int attempt, Runnable action) {
        SwingUtilities.invokeLater(() -> { if (attempt == generation) action.run(); });
    }

    // ---------------------------------------------------------------- 대기실

    private int activePeers() {
        return (int) peers.stream().filter(peer -> !peer.gone).count();
    }

    private void changeMode(BattleMode selected) {
        if (!host || phase != Phase.ROOM || selected == mode) return;
        mode = selected;
        clearReady();
        refreshRoom();
    }

    private void ready() {
        if (phase != Phase.ROOM) return;
        if (host) {
            if (activePeers() < 1) return;
            hostReady = true;
            refreshRoom();
            startWhenReady();
        } else if (me >= 0 && !localReady) {
            localReady = true;
            int version = roomVersion;
            sendToHost(Message.READY, out -> out.writeInt(version));
            showClientRoom();
        }
    }

    private void clearReady() {
        roomVersion++;
        hostReady = false;
        peers.forEach(peer -> peer.ready = false);
    }

    /** 방장이 대기실 정보를 화면에 그리고 모든 참가자에게 보낸다. 나간 참가자는 목록에서 뺀다. */
    private void refreshRoom() {
        peers.removeIf(peer -> peer.gone);
        int players = 1 + peers.size();
        boolean[] flags = new boolean[players];
        flags[0] = hostReady;
        for (int i = 0; i < peers.size(); i++) flags[i + 1] = peers.get(i).ready;
        int mask = 0;
        for (int i = 0; i < players; i++) if (flags[i]) mask |= 1 << i;
        int readyMask = mask;
        int version = roomVersion;
        for (int i = 0; i < peers.size(); i++) {
            int index = i + 1;
            send(peers.get(i), Message.ROOM, out -> {
                out.writeInt(version);
                out.writeByte(index);
                out.writeByte(players);
                out.writeByte(mode.ordinal());
                out.writeByte(readyMask);
            });
        }
        if (phase == Phase.ROOM) {
            lobbyScreen.showRoom(true, names(players, 0), flags, mode, players >= 2 && !hostReady, hostReady);
        }
    }

    private void showClientRoom() {
        if (me < 0) return;
        boolean[] flags = readyFlags.clone();
        if (localReady && me < flags.length) flags[me] = true;
        lobbyScreen.showRoom(false, names(count, me), flags, mode, !localReady, localReady);
    }

    private static List<String> names(int players, int me) {
        List<String> names = new ArrayList<>();
        for (int index = 0; index < players; index++) {
            String name = index == 0 ? "방장" : "참가자 " + index;
            names.add(index == me ? name + " (나)" : name);
        }
        return names;
    }

    private void startWhenReady() {
        if (!host || phase != Phase.ROOM || activePeers() < 1 || !hostReady) return;
        if (peers.stream().anyMatch(peer -> !peer.ready)) return;
        round++;
        int players = 1 + peers.size();
        int announced = round;
        broadcast(Message.START, out -> {
            out.writeInt(announced);
            out.writeByte(players);
            out.writeByte(mode.ordinal());
        });
        startRound(players);
    }

    // ---------------------------------------------------------------- 대전

    private void startRound(int players) {
        phase = Phase.PLAYING;
        count = players;
        battleScreen.hideResult();
        battleScreen.setPlayers(baseNames(players), me);
        battleScreen.setMode(mode.toString() + " · " + players + "명");
        battleScreen.setStatus(null);
        if (mode.isTimeLimited()) battleScreen.setRemainingMillis(BattleRules.DEFAULT_TIME_LIMIT_MILLIS);
        else battleScreen.hideTimer();
        bindKeys();
        cards.show(this, BATTLE_CARD);
        battleScreen.focusBoards();
        if (!host) return;

        long now = System.nanoTime();
        Difficulty difficulty = settings() == null ? Difficulty.NORMAL : settings().difficulty();
        sessions = new PlayerSession[players];
        out = new boolean[players];
        changed = new boolean[players];
        java.util.Arrays.fill(changed, true);
        nextDrop = new long[players];
        eliminated.clear();
        for (int index = 0; index < players; index++) {
            PlayerSession session = new PlayerSession();
            session.start(mode, difficulty);
            int attacker = index;
            session.setAttackListener(lines -> {
                int target = MultiBattleRules.attackTarget(attacker, out);
                if (target >= 0 && sessions[target].receiveAttack(lines) > 0) changed[target] = true;
            });
            sessions[index] = session;
            nextDrop[index] = now + TimeUnit.MILLISECONDS.toNanos(session.gravityIntervalMillis());
        }
        deadline = now + TimeUnit.MILLISECONDS.toNanos(BattleRules.DEFAULT_TIME_LIMIT_MILLIS);
        dirty = true;
        publish(now);
    }

    private static List<String> baseNames(int players) {
        return names(players, -1);
    }

    private GameSettings settings() {
        return app.snapshot().settings();
    }

    private void bindKeys() {
        battleScreen.clearKeys();
        GameSettings settings = settings();
        Map<String, Integer> keys = settings == null ? GameSettings.DEFAULT_KEY_BINDINGS : settings.keyBindings();
        GameAction[] actions = {GameAction.LEFT, GameAction.RIGHT, GameAction.DOWN,
                GameAction.ROTATE_CLOCKWISE, GameAction.HARD_DROP};
        String[] labels = {"왼쪽", "오른쪽", "내리기", "회전", "떨어뜨리기"};
        List<String> guide = new ArrayList<>();
        for (int i = 0; i < actions.length; i++) {
            GameAction action = actions[i];
            int key = keys.get(action.name());
            battleScreen.bindKey(key, () -> input(action));
            guide.add(SwingKeyBindings.keyText(key) + " " + labels[i]);
        }
        guide.add("Esc 나가기");
        battleScreen.bindKey(KeyEvent.VK_ESCAPE, () -> reset("대전에서 나왔습니다.", false));
        battleScreen.setGuide(String.join(" · ", guide));
    }

    private void input(GameAction action) {
        if (phase != Phase.PLAYING) return;
        if (host) {
            apply(0, action);
        } else {
            int current = round;
            sendToHost(Message.INPUT, out -> { out.writeInt(current); out.writeByte(action.ordinal()); });
        }
    }

    /** 방장이 플레이어 한 명의 행동을 처리한다. */
    private void apply(int player, GameAction action) {
        if (phase != Phase.PLAYING || player >= sessions.length || out[player]) return;
        long now = System.nanoTime();
        if (mode.isTimeLimited() && now >= deadline) {
            publish(now);
            return;
        }
        var result = sessions[player].apply(action);
        changed[player] = true;
        dirty = true;
        boolean newlyOut = markEliminations();
        if (result.clearedRows() > 0 || newlyOut || now >= nextReport) publish(now);
    }

    private boolean markEliminations() {
        boolean changed = false;
        for (int index = 0; index < sessions.length; index++) {
            if (!out[index] && sessions[index].isGameOver()) {
                out[index] = true;
                this.changed[index] = true;
                eliminated.add(index);
                changed = true;
            }
        }
        return changed;
    }

    private void tick() {
        long now = System.nanoTime();
        if (!host && hostLink != null && now >= nextPing) {
            nextPing = now + TimeUnit.MILLISECONDS.toNanos(500);
            sendToHost(Message.PING, out -> out.writeLong(now));
        }
        if (!host || phase != Phase.PLAYING) return;
        if (mode.isTimeLimited() && now >= deadline) {
            publish(now);
            return;
        }
        for (int index = 0; index < sessions.length && phase == Phase.PLAYING; index++) {
            if (!out[index] && now >= nextDrop[index]) {
                sessions[index].apply(GameAction.TICK);
                changed[index] = true;
                nextDrop[index] = now + TimeUnit.MILLISECONDS.toNanos(sessions[index].gravityIntervalMillis());
                dirty = true;
            }
        }
        boolean newlyOut = markEliminations();
        if (phase == Phase.PLAYING && (newlyOut || (now >= nextReport && (dirty || mode.isTimeLimited())))) {
            publish(now);
        }
    }

    /**
     * 방장이 승패를 판정하고 보드를 그린 뒤 참가자에게 보낸다. 전송량을 줄이려고 바뀐 보드만 보내며,
     * 시간제한 모드에서는 남은 시간을 알리도록 바뀐 보드가 없어도 한 장은 보낸다. 끝날 때는 모든 보드를 보낸다.
     */
    private void publish(long now) {
        if (phase != Phase.PLAYING) return;
        long remaining = mode.isTimeLimited()
                ? Math.max(0, TimeUnit.NANOSECONDS.toMillis(deadline - now)) : -1;
        int current = round;
        PlayerSnapshot[] snapshots = new PlayerSnapshot[sessions.length];
        long[] scores = new long[sessions.length];
        for (int index = 0; index < sessions.length; index++) {
            snapshots[index] = sessions[index].snapshot();
            scores[index] = snapshots[index].score();
        }
        var outcome = MultiBattleRules.decide(out, scores, mode.isTimeLimited() && now >= deadline);
        boolean sentAny = false;
        for (int index = 0; index < sessions.length; index++) {
            boolean send = outcome.finished() || changed[index]
                    || (remaining >= 0 && !sentAny && index == sessions.length - 1);
            battleScreen.render(index, snapshots[index], out[index]);
            if (!send) continue;
            sentAny = true;
            changed[index] = false;
            PlayerSnapshot snapshot = snapshots[index];
            boolean isOut = out[index];
            int player = index;
            broadcast(Message.BOARD, stream -> {
                stream.writeInt(current);
                stream.writeByte(player);
                stream.writeLong(remaining);
                stream.writeBoolean(isOut);
                LanSnapshotCodec.write(stream, snapshot);
            });
        }
        if (remaining >= 0) battleScreen.setRemainingMillis(remaining);
        dirty = false;
        nextReport = now + TimeUnit.MILLISECONDS.toNanos(mode.isTimeLimited() ? 80 : REPORT_MILLIS);
        if (!outcome.finished()) return;

        List<Integer> ranking = MultiBattleRules.ranking(out, scores, eliminated);
        int winner = outcome.winner();
        broadcast(Message.RESULT, stream -> {
            stream.writeInt(current);
            stream.writeByte(winner < 0 ? NO_WINNER : winner);
            stream.writeByte(ranking.size());
            for (int index : ranking) stream.writeByte(index);
        });
        finishRound(winner, ranking, scores);
        // 결과를 보는 동안에도 방은 다시 열려 있다. 나간 참가자를 정리하고 준비 상태를 지운다.
        clearReady();
        refreshRoom();
    }

    private void finishRound(int winner, List<Integer> ranking, long[] scores) {
        phase = Phase.ROOM;
        localReady = false;
        battleScreen.clearKeys();
        List<String> names = baseNames(count);
        String title = winner < 0 ? "무승부" : (winner == me ? "승리!" : names.get(winner) + " 승리");
        List<String> lines = new ArrayList<>();
        for (int place = 0; place < ranking.size(); place++) {
            int index = ranking.get(place);
            if (index >= names.size()) continue;
            lines.add((place + 1) + "위  " + names.get(index) + (index == me ? " (나)" : "")
                    + "  " + scores[index] + "점");
        }
        battleScreen.setStatus(null);
        battleScreen.showResult(title, lines, () -> {
            battleScreen.hideResult();
            cards.show(this, LOBBY_CARD);
            if (host) refreshRoom();
            else showClientRoom();
            lobbyScreen.focusReady();
        });
    }

    // ---------------------------------------------------------------- 수신

    private void receiveFromPeer(Peer peer, byte[] data) {
        int index = peers.indexOf(peer) + 1;
        if (index <= 0 || peer.gone) return;
        try (var in = new DataInputStream(new ByteArrayInputStream(data))) {
            Message kind = readEnum(in, Message.values());
            switch (kind) {
                case READY -> {
                    int version = in.readInt();
                    // 참가자가 누른 뒤 모드가 바뀌었거나 인원이 바뀌었으면 그 준비는 무효다.
                    if (phase != Phase.ROOM || version != roomVersion) return;
                    peer.ready = true;
                    refreshRoom();
                    startWhenReady();
                }
                case INPUT -> {
                    int inputRound = in.readInt();
                    GameAction action = readEnum(in, GameAction.values());
                    require(action.ordinal() < GameAction.TICK.ordinal());
                    if (inputRound == round) apply(index, action);
                }
                case PING -> {
                    long stamp = in.readLong();
                    send(peer, Message.PONG, out -> out.writeLong(stamp));
                }
                default -> throw new IOException("지원하지 않는 메시지입니다.");
            }
        } catch (IOException e) {
            peerLost(peer);
        }
    }

    /** 참가자 연결이 끊겼다. 대기실이면 목록에서 빼고, 대전 중이면 탈락으로 처리한다. */
    private void peerLost(Peer peer) {
        if (peer.gone) return;
        peer.gone = true;
        peer.link.close();
        int index = peers.indexOf(peer) + 1;
        if (phase == Phase.PLAYING) {
            if (index > 0 && index < out.length && !out[index]) {
                out[index] = true;
                changed[index] = true;
                eliminated.add(index);
                dirty = true;
                publish(System.nanoTime());
            }
            if (phase == Phase.PLAYING) battleScreen.setStatus("참가자 " + index + "의 연결이 끊겨 탈락 처리했습니다.");
        } else {
            clearReady();
            refreshRoom();
            lobbyScreen.showStatus("참가자가 나갔습니다.", true);
        }
    }

    private void receiveFromHost(byte[] data) {
        try (var in = new DataInputStream(new ByteArrayInputStream(data))) {
            Message kind = readEnum(in, Message.values());
            switch (kind) {
                case ROOM -> {
                    int version = in.readInt();
                    boolean sameRoom = version == roomVersion;
                    roomVersion = version;
                    me = in.readUnsignedByte();
                    count = in.readUnsignedByte();
                    require(count >= 1 && count <= MultiBattleRules.MAX_PLAYERS && me < count);
                    mode = readEnum(in, BattleMode.values());
                    int mask = in.readUnsignedByte();
                    readyFlags = new boolean[count];
                    for (int i = 0; i < count; i++) readyFlags[i] = (mask & (1 << i)) != 0;
                    // 같은 대기실 번호에서 이미 준비를 보냈으면, 방장이 처리하기 전의 방 정보가 와도 준비를 유지한다.
                    localReady = readyFlags[me] || (sameRoom && localReady);
                    if (phase == Phase.ROOM && !battleScreen.isResultVisible()) {
                        showClientRoom();
                        lobbyScreen.showStatus("방에 참가했습니다. 모두 '게임 시작'을 누르면 시작합니다.", false);
                    }
                }
                case START -> {
                    require(phase == Phase.ROOM && me >= 0);
                    round = in.readInt();
                    int players = in.readUnsignedByte();
                    require(players >= MultiBattleRules.MIN_PLAYERS && players <= MultiBattleRules.MAX_PLAYERS);
                    mode = readEnum(in, BattleMode.values());
                    startRound(players);
                }
                case BOARD -> {
                    if (in.readInt() != round || phase != Phase.PLAYING) return;
                    int index = in.readUnsignedByte();
                    require(index < count);
                    long remaining = in.readLong();
                    boolean isOut = in.readBoolean();
                    battleScreen.render(index, LanSnapshotCodec.read(in, mode), isOut);
                    if (remaining >= 0) battleScreen.setRemainingMillis(remaining);
                }
                case RESULT -> {
                    if (in.readInt() != round || phase != Phase.PLAYING) return;
                    int winner = in.readUnsignedByte();
                    int size = in.readUnsignedByte();
                    require(size <= count && (winner == NO_WINNER || winner < count));
                    List<Integer> ranking = new ArrayList<>();
                    for (int i = 0; i < size; i++) ranking.add(in.readUnsignedByte());
                    long[] scores = new long[count];
                    for (int i = 0; i < count; i++) {
                        PlayerSnapshot snapshot = battleScreen.snapshot(i);
                        scores[i] = snapshot == null ? 0 : snapshot.score();
                    }
                    finishRound(winner == NO_WINNER ? MultiBattleRules.DRAW : winner, ranking, scores);
                }
                case PONG -> pong(in.readLong());
                case REJECT -> {
                    reset("방이 가득 찼거나 이미 대전 중이라 참가할 수 없습니다.", true);
                    return;
                }
                default -> throw new IOException("지원하지 않는 메시지입니다.");
            }
            require(in.available() == 0);
        } catch (IOException e) {
            reset("방장과 주고받은 메시지가 올바르지 않습니다.", true);
        }
    }

    private void pong(long stamp) throws IOException {
        long now = System.nanoTime();
        require(now - stamp >= 0);
        slowPings = now - stamp > TimeUnit.MILLISECONDS.toNanos(200) ? slowPings + 1 : 0;
        lagging = slowPings >= 3;
        if (phase == Phase.PLAYING) battleScreen.setStatus(lagging ? "랙 걸린 상태" : null);
    }

    // ---------------------------------------------------------------- 전송

    private static byte[] frame(Message kind, Payload payload) {
        try {
            var bytes = new ByteArrayOutputStream();
            try (var out = new DataOutputStream(bytes)) {
                out.writeByte(kind.ordinal());
                payload.write(out);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void send(Peer peer, Message kind, Payload payload) {
        if (peer.gone) return;
        if (!peer.link.send(frame(kind, payload))) {
            SwingUtilities.invokeLater(() -> peerLost(peer));
        }
    }

    private void broadcast(Message kind, Payload payload) {
        byte[] bytes = frame(kind, payload);
        for (Peer peer : List.copyOf(peers)) {
            if (!peer.gone && !peer.link.send(bytes)) SwingUtilities.invokeLater(() -> peerLost(peer));
        }
    }

    private void sendToHost(Message kind, Payload payload) {
        if (hostLink == null) return;
        if (!hostLink.send(frame(kind, payload))) reset("방장과의 연결이 끊겼거나 전송이 지연되었습니다.", true);
    }

    private static <T> T readEnum(DataInputStream in, T[] values) throws IOException {
        int index = in.readUnsignedByte();
        require(index < values.length);
        return values[index];
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("지원하지 않는 대전 메시지입니다.");
    }

    // ---------------------------------------------------------------- 종료

    private void reset(String message, boolean warning) {
        close();
        lobbyScreen.showStatus(message, warning);
        lobbyScreen.focusConnection();
    }

    @Override public void close() {
        generation++;
        phase = Phase.IDLE;
        timer.stop();
        battleScreen.clearKeys();
        battleScreen.hideResult();
        for (Peer peer : peers) peer.link.close();
        peers.clear();
        if (hostLink != null) hostLink.close();
        hostLink = null;
        closeQuietly(listener);
        closeQuietly(connectingSocket);
        listener = null;
        connectingSocket = null;
        hostReady = localReady = lagging = false;
        slowPings = 0;
        me = 0;
        count = 0;
        cards.show(this, LOBBY_CARD);
        lobbyScreen.showConnection(false);
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) return;
        try {
            closeable.close();
        } catch (Exception ignored) {
            // 닫는 중 오류가 나도 처음 화면으로 돌아간다.
        }
    }

    MultiLobbyScreen lobbyScreen() {
        return lobbyScreen;
    }

    MultiBattleScreen battleScreen() {
        return battleScreen;
    }
}
