package tetris.lan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tetris.app.AppController;
import tetris.game.BattleMode;
import tetris.game.GameEngine;
import tetris.game.PlayerSnapshot;
import tetris.loop.GameLoop;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreRepository;
import tetris.settings.GameSettings;
import tetris.settings.SettingsRepository;
import tetris.settings.SettingsService;
import tetris.ui.MultiBattleScreen;

/** 같은 PC의 루프백 TCP로 방장 한 명과 참가자 여러 명을 연결해 여러 명 대전을 확인한다. */
class MultiLobbyTest {
    @TempDir Path directory;
    private final List<Peer> opened = new ArrayList<>();

    private record Peer(AppController app, MultiLobby lobby) { }

    @AfterEach
    void closeAll() throws Exception {
        onEdt(() -> {
            for (Peer peer : opened) {
                peer.lobby.close();
                peer.app.exit();
            }
            return null;
        });
    }

    @Test
    void threePlayersJoinPlayAndTheLastOneStandingWins() throws Exception {
        Peer host = onEdt(() -> open("host"));
        int port = openRoom(host);
        Peer first = onEdt(() -> openWithPort("first", port));
        Peer second = onEdt(() -> openWithPort("second", port));
        join(first);
        await(() -> statusOf(host).contains("참가자가 들어왔습니다"));
        join(second);
        await(() -> roomText(host).contains("3. 참가자 2"));
        await(() -> roomText(second).contains("참가자 2 (나)"));
        assertTrue(onEdt(() -> roomText(first).contains("참가자 1 (나)")));

        // 방장만 모드를 고를 수 있고, 참가자에게 전달된다.
        onEdt(() -> { button(host.lobby, BattleMode.ITEM.toString()).doClick(0); return null; });
        await(() -> selected(first, BattleMode.ITEM) && selected(second, BattleMode.ITEM));
        assertFalse(onEdt(() -> button(first.lobby, BattleMode.ITEM.toString()).isEnabled()));

        // 모두 '게임 시작'을 눌러야 시작한다.
        onEdt(() -> { button(host.lobby, "게임 시작").doClick(0); button(first.lobby, "게임 시작").doClick(0); return null; });
        await(() -> roomText(host).contains("참가자 1  · 준비 완료"));
        assertFalse(onEdt(() -> battle(host).isShowing() || battle(host).playerCount() == 3));
        onEdt(() -> { button(second.lobby, "게임 시작").doClick(0); return null; });
        await(() -> battle(host).playerCount() == 3 && battle(first).playerCount() == 3
                && battle(second).playerCount() == 3);
        assertEquals("참가자 1 (나)", onEdt(() -> battle(first).playerName(1)));
        assertTrue(onEdt(() -> battle(second).statusText().isBlank()));

        // 참가자의 입력이 방장에게 가고, 모든 화면에 같은 보드가 나타난다.
        await(() -> snapshot(first, 1) != null && snapshot(host, 1) != null);
        long before = onEdt(() -> snapshot(host, 1).score());
        onEdt(() -> { press(first, hardDropKey()); return null; });
        await(() -> snapshot(host, 1).score() > before);
        await(() -> snapshot(second, 1).score() == snapshot(host, 1).score());

        // 참가자 2가 대전 중에 나가면 탈락으로 처리하고 대전은 계속된다.
        onEdt(() -> { press(second, java.awt.event.KeyEvent.VK_ESCAPE); return null; });
        await(() -> battle(host).playerName(2).endsWith("탈락"));
        await(() -> battle(first).playerName(2).endsWith("탈락"));
        assertTrue(onEdt(() -> statusOf(second).contains("대전에서 나왔습니다")));

        // 방장이 블록을 계속 떨어뜨려 쌓이면 마지막으로 남은 참가자 1이 이긴다.
        for (int i = 0; i < 60 && !onEdt(() -> battle(host).isResultVisible()); i++) {
            onEdt(() -> { press(host, hardDropKey()); return null; });
            Thread.sleep(5);
        }
        await(() -> battle(host).isResultVisible() && battle(first).isResultVisible());
        assertTrue(onEdt(() -> resultText(first).contains("승리!")));
        assertTrue(onEdt(() -> resultText(host).contains("참가자 1 승리")));
        assertTrue(onEdt(() -> resultText(host).contains("1위  참가자 1")));

        // 결과 뒤 대기실로 돌아오면 나간 참가자는 빠지고 다시 시작할 수 있다.
        onEdt(() -> { button(host.lobby, "대기실로").doClick(0); button(first.lobby, "대기실로").doClick(0); return null; });
        await(() -> roomText(host).contains("2. 참가자 1") && roomText(host).contains("3. 빈 자리"));
        onEdt(() -> { button(host.lobby, "게임 시작").doClick(0); button(first.lobby, "게임 시작").doClick(0); return null; });
        await(() -> !battle(host).isResultVisible() && battle(host).playerCount() == 2
                && battle(first).playerCount() == 2 && !battle(first).isResultVisible());
    }

    @Test
    void readySentBeforeAModeChangeDoesNotCountForTheNewMode() throws Exception {
        Peer host = onEdt(() -> open("host3"));
        int port = openRoom(host);
        Peer first = onEdt(() -> openWithPort("first3", port));
        join(first);
        await(() -> roomText(first).contains("참가자 1 (나)"));
        int oldVersion = onEdt(() -> roomVersion(host.lobby));

        // 참가자가 준비를 보낸 사이 방장이 모드를 바꾼 상황: 지난 번호의 준비 신호가 늦게 도착한다.
        onEdt(() -> { button(host.lobby, BattleMode.TIME_LIMIT.toString()).doClick(0); return null; });
        await(() -> selected(first, BattleMode.TIME_LIMIT));
        onEdt(() -> {
            var bytes = new java.io.ByteArrayOutputStream();
            try (var out = new java.io.DataOutputStream(bytes)) {
                out.writeByte(1); // READY
                out.writeInt(oldVersion);
            }
            var peers = MultiLobby.class.getDeclaredField("peers");
            peers.setAccessible(true);
            Object peer = ((List<?>) peers.get(host.lobby)).getFirst();
            var receive = MultiLobby.class.getDeclaredMethod("receiveFromPeer", peer.getClass(), byte[].class);
            receive.setAccessible(true);
            receive.invoke(host.lobby, peer, bytes.toByteArray());
            return null;
        });
        assertTrue(onEdt(() -> roomText(host).contains("참가자 1  · 대기 중")), "지난 준비 신호는 무시한다.");

        // 새 모드에서 다시 누르면 준비가 반영된다.
        onEdt(() -> { button(first.lobby, "게임 시작").doClick(0); return null; });
        await(() -> roomText(host).contains("참가자 1  · 준비 완료"));
    }

    private static int roomVersion(MultiLobby lobby) throws ReflectiveOperationException {
        var field = MultiLobby.class.getDeclaredField("roomVersion");
        field.setAccessible(true);
        return field.getInt(lobby);
    }

    @Test
    void joiningDuringAMatchIsRejectedAndHostLeavingDisconnectsEveryone() throws Exception {
        Peer host = onEdt(() -> open("host2"));
        int port = openRoom(host);
        Peer first = onEdt(() -> openWithPort("first2", port));
        join(first);
        await(() -> roomText(first).contains("참가자 1 (나)"));
        onEdt(() -> { button(first.lobby, "게임 시작").doClick(0); return null; });
        await(() -> roomText(host).contains("준비 완료"));
        onEdt(() -> { button(host.lobby, "게임 시작").doClick(0); return null; });
        await(() -> battle(first).playerCount() == 2);

        Peer late = onEdt(() -> openWithPort("late", port));
        join(late);
        await(() -> statusOf(late).contains("참가할 수 없습니다"));

        onEdt(() -> { press(host, java.awt.event.KeyEvent.VK_ESCAPE); return null; });
        await(() -> statusOf(first).contains("방장과의 연결이 끊겼습니다"));
        assertTrue(onEdt(() -> button(first.lobby, "참가하기").isEnabled()));
    }

    @Test
    void badAddressAndRefusedRoomExplainWhatToCheck() throws Exception {
        Peer peer = onEdt(() -> open("alone"));
        onEdt(() -> {
            textField(peer.lobby).setText("999.1.1.1");
            button(peer.lobby, "참가하기").doClick(0);
            return null;
        });
        await(() -> statusOf(peer).contains("IPv4 주소를 입력"));
        int unused;
        try (var socket = new java.net.ServerSocket(0)) {
            unused = socket.getLocalPort();
        }
        Peer refused = onEdt(() -> {
            Peer p = openWithPort("refused", unused);
            textField(p.lobby).setText("127.0.0.1");
            button(p.lobby, "참가하기").doClick(0);
            return p;
        });
        await(() -> statusOf(refused).contains("방화벽"));
        onEdt(() -> {
            button(refused.lobby, "1:1 대전").doClick(0);
            return null;
        });
    }

    @Test
    void hubSwitchesBetweenOneOnOneAndMultiScreens() throws Exception {
        onEdt(() -> {
            var settings = new SettingsService(new SettingsRepository(directory.resolve("hub.properties")));
            AppController app = new AppController(() -> { }, new GameEngine(), new GameLoop(), ignored -> { },
                    ignored -> { }, new ScoreBoardService(new ScoreRepository(directory.resolve("hub-scores"))),
                    settings, null);
            app.start();
            LanHub hub = new LanHub(new LanLobby(app, directory.resolve("hub.txt"), 0), app);
            app.setP2PLobby(hub, hub::show);
            app.showP2PLobby();
            button(hub, "여러 명 대전").doClick(0);
            assertTrue(hub.multi().isShowing() || hub.multi().isVisible());
            assertTrue(visible(hub).anyMatch(c -> c instanceof JButton b && "방 만들기".equals(b.getText())));
            button(hub.multi(), "1:1 대전").doClick(0);
            assertTrue(visible(hub).anyMatch(c -> c instanceof JButton b && "서버 열기".equals(b.getText())));
            button(hub, "여러 명 대전").doClick(0);
            hub.show();
            assertTrue(visible(hub).anyMatch(c -> c instanceof JButton b && "서버 열기".equals(b.getText())),
                    "연결하지 않은 상태로 다시 들어오면 P2P 첫 화면이다.");
            hub.close();
            app.exit();
            return null;
        });
    }

    // ---------------------------------------------------------------- 도우미

    private Peer open(String name) {
        return openWithPort(name, 0);
    }

    private Peer openWithPort(String name, int port) {
        var settings = new SettingsService(new SettingsRepository(directory.resolve(name + ".properties")));
        AppController app = new AppController(() -> { }, new GameEngine(), new GameLoop(), ignored -> { },
                ignored -> { }, new ScoreBoardService(new ScoreRepository(directory.resolve(name + "-scores"))),
                settings, null);
        app.start();
        MultiLobby lobby = new MultiLobby(app, () -> { }, port);
        Peer peer = new Peer(app, lobby);
        opened.add(peer);
        return peer;
    }

    private static int openRoom(Peer host) throws Exception {
        onEdt(() -> {
            host.lobby.lobbyScreen().setHostAddress("127.0.0.1");
            button(host.lobby, "방 만들기").doClick(0);
            return null;
        });
        await(() -> statusOf(host).contains("방 대기 중"));
        return onEdt(() -> {
            String status = statusOf(host);
            int start = status.indexOf("TCP ") + 4;
            return Integer.parseInt(status.substring(start, status.indexOf(' ', start)).trim());
        });
    }

    private static void join(Peer peer) throws Exception {
        onEdt(() -> {
            textField(peer.lobby).setText("127.0.0.1");
            button(peer.lobby, "참가하기").doClick(0);
            return null;
        });
    }

    private static String statusOf(Peer peer) {
        return peer.lobby.lobbyScreen().statusText();
    }

    private static String roomText(Peer peer) {
        return visible(peer.lobby.lobbyScreen()).filter(JLabel.class::isInstance)
                .map(c -> ((JLabel) c).getText()).reduce("", (a, b) -> a + "|" + b);
    }

    private static boolean selected(Peer peer, BattleMode mode) {
        return roomText(peer).contains("선택된 모드: " + mode);
    }

    private static MultiBattleScreen battle(Peer peer) {
        return peer.lobby.battleScreen();
    }

    private static PlayerSnapshot snapshot(Peer peer, int index) {
        MultiBattleScreen screen = battle(peer);
        return screen.playerCount() > index ? screen.snapshot(index) : null;
    }

    private static String resultText(Peer peer) {
        return tree(battle(peer)).filter(JLabel.class::isInstance)
                .map(c -> ((JLabel) c).getText()).reduce("", (a, b) -> a + "|" + b);
    }

    private static JButton button(Component root, String label) {
        return visible(root).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(b -> label.equals(b.getText())).findFirst()
                .orElseThrow(() -> new AssertionError("버튼 없음: " + label));
    }

    private static JTextField textField(Component root) {
        return tree(root).filter(JTextField.class::isInstance).map(JTextField.class::cast).findFirst().orElseThrow();
    }

    private static void press(Peer peer, int keyCode) {
        MultiBattleScreen screen = battle(peer);
        Object name = screen.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke(keyCode, 0, false));
        if (name == null) return;
        screen.getActionMap().get(name).actionPerformed(new ActionEvent(screen, ActionEvent.ACTION_PERFORMED, ""));
    }

    private static int hardDropKey() {
        return GameSettings.DEFAULT_KEY_BINDINGS.get("HARD_DROP");
    }

    private static Stream<Component> visible(Component root) {
        if (!root.isVisible()) return Stream.empty();
        if (root instanceof Container container) {
            return Stream.concat(Stream.of(root), Stream.of(container.getComponents()).flatMap(MultiLobbyTest::visible));
        }
        return Stream.of(root);
    }

    private static Stream<Component> tree(Component root) {
        if (root instanceof Container container) {
            return Stream.concat(Stream.of(root), Stream.of(container.getComponents()).flatMap(MultiLobbyTest::tree));
        }
        return Stream.of(root);
    }

    private static void await(Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < deadline) {
            if (onEdt(condition)) return;
            Thread.sleep(15);
        }
        fail("여러 명 대전 상태가 시간 안에 바뀌지 않았습니다.");
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }
}
