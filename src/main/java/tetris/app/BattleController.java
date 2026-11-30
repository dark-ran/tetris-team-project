package tetris.app;

import java.awt.event.KeyEvent;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import tetris.ai.ComputerPlayer;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import tetris.game.BattleMode;
import tetris.game.BattleOutcome;
import tetris.game.BattleRules;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.PlayerSession;
import tetris.game.PlayerSnapshot;
import tetris.input.KeyMapper;
import tetris.loop.PlayerGameThread;
import tetris.settings.GameSettings;
import tetris.settings.SettingsService;
import tetris.ui.BattleScreen;
import tetris.ui.SwingKeyBindings;

/** 한 PC에서 두 플레이어의 대전 진행을 관리한다. */
public final class BattleController {
    static final int COMPUTER_EASY_MILLIS = 1_000;
    static final int COMPUTER_NORMAL_MILLIS = 750;
    static final int COMPUTER_HARD_MILLIS = 500;
    static final String COMPUTER_GUIDE = "컴퓨터가 조작합니다";

    private final AppController app;
    private final SettingsService settingsService;
    private final KeyMapper keyMapper = new KeyMapper();

    private PlayerSession p1;
    private PlayerSession p2;
    private PlayerGameThread thread1;
    private PlayerGameThread thread2;

    private BattleScreen screen;
    private BattleMode mode;

    private final Timer timer;
    private final Timer computerTimer;
    private ComputerPlayer computer;
    private boolean running;
    private boolean paused;
    private boolean escapePressed;

    private long startedAt;
    private long pausedAt;

    public BattleController(AppController app, SettingsService settingsService) {
        this.app = Objects.requireNonNull(app);
        this.settingsService = Objects.requireNonNull(settingsService);

        timer = new Timer(50, event -> refresh());
        computerTimer = new Timer(COMPUTER_NORMAL_MILLIS, event -> playComputerTurn());
        app.setLocalBattleStarter(this::start);
        app.setComputerBattleStarter(this::startAgainstComputer);
        settingsService.addChangeListener(this::onSettingsChanged);
    }

    /** 새로운 로컬 대전을 시작한다. */
    public void start(BattleMode mode, BattleScreen screen) {
        start(mode, screen, false);
    }

    /** P2를 컴퓨터가 조작하는 대전을 시작한다. */
    public void startAgainstComputer(BattleMode mode, BattleScreen screen) {
        start(mode, screen, true);
    }

    private void start(BattleMode mode, BattleScreen screen, boolean againstComputer) {
        stop();
        computer = againstComputer
                ? new ComputerPlayer(computerDelayMillis(settingsService.current().difficulty())) : null;

        this.mode = Objects.requireNonNull(mode);
        this.screen = Objects.requireNonNull(screen);

        GameSettings settings = settingsService.current();

        p1 = new PlayerSession();
        p2 = new PlayerSession();

        // 플레이어별 게임 초기화
        p1.start(mode, settings.difficulty());
        p2.start(mode, settings.difficulty());

        // 상대방에게 공격 줄 전달
        p1.setAttackListener(p2::receiveAttack);
        p2.setAttackListener(p1::receiveAttack);

        // 플레이어별 게임 스레드 생성
        thread1 = new PlayerGameThread(p1, this::refresh);
        thread2 = new PlayerGameThread(p2, this::refresh);

        screen.hideResult();
        screen.setStatusMessage(null, false);
        screen.setMode(mode);
        applyKeyBindings(settings);

        // 일시정지 메뉴: 재개 / 설정 / 시작 메뉴 / 종료
        screen.setMenuActions(this::resumeFromMenu, app::showSettings,
                app::showStartMenu, app::exit);

        running = true;
        paused = false;
        escapePressed = false;
        startedAt = System.nanoTime();

        screen.render(p1.snapshot(), p2.snapshot());

        if (mode.isTimeLimited()) {
            screen.setRemainingMillis(BattleRules.DEFAULT_TIME_LIMIT_MILLIS);
        } else {
            screen.hideTimer();
        }

        thread1.start();
        thread2.start();
        timer.start();
        if (computer != null) {
            computerTimer.setInitialDelay(computerDelayMillis(settings.difficulty()));
            computerTimer.setDelay(computerDelayMillis(settings.difficulty()));
            computerTimer.start();
        }

        screen.showScreen();
    }

    /** 대전 도중 설정에서 키를 바꾸면 진행 중인 판에도 바로 적용한다. */
    private void onSettingsChanged(GameSettings settings) {
        if (!running || screen == null) return;
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> onSettingsChanged(settings));
            return;
        }
        thread1.clearPressedKeys();
        thread2.clearPressedKeys();
        applyKeyBindings(settings);
    }

    /** 설정의 P1/P2 키로 입력과 조작 안내를 다시 연결한다. */
    private void applyKeyBindings(GameSettings settings) {
        keyMapper.updateBattleBindings(
                settings.p1KeyBindings(), settings.p2KeyBindings());

        screen.clearKeys();
        bindKeys(settings);

        screen.setControlsGuide(
                controlsGuide(settings.p1KeyBindings()),
                computer != null ? COMPUTER_GUIDE : controlsGuide(settings.p2KeyBindings()));
    }

    /** P1/P2 조작 키를 연결한다. */
    private void bindKeys(GameSettings settings) {
        for (int code : settings.p1KeyBindings().values()) {
            bindKey(code);
        }

        // 컴퓨터 대전에서는 P2 키를 연결하지 않는다. P2는 컴퓨터만 조작한다.
        if (computer == null) {
            for (int code : settings.p2KeyBindings().values()) {
                bindKey(code);
            }
        }

        // Esc로 두 플레이어를 동시에 일시정지하고 메뉴를 연다.
        // 메뉴가 떠 있을 때의 Esc는 BattleScreen이 받아 재개 동작을 부른다.
        screen.bindKey(KeyEvent.VK_ESCAPE, () -> {
            if (!escapePressed) {
                escapePressed = true;
                openMenu();
            }
        }, () -> escapePressed = false);
    }

    private void bindKey(int code) {
        KeyMapper.BattleInput input = keyMapper.mapBattle(code);
        if (input == null) return;

        PlayerGameThread thread = input.player() == 1
                ? thread1 : thread2;

        screen.bindKey(code,
                () -> thread.press(input.action()),
                () -> thread.release(input.action()));
    }

    /** 현재 설정에 맞는 조작 안내 문구를 만든다. */
    private String controlsGuide(java.util.Map<String, Integer> keys) {
        return keyText(keys, GameAction.LEFT) + "/"
                + keyText(keys, GameAction.RIGHT) + " 이동 · "
                + keyText(keys, GameAction.DOWN) + " 아래 · "
                + keyText(keys, GameAction.ROTATE_CLOCKWISE) + " 회전 · "
                + keyText(keys, GameAction.HARD_DROP) + " 바로 내리기";
    }

    private String keyText(java.util.Map<String, Integer> keys, GameAction action) {
        return SwingKeyBindings.keyText(keys.get(action.name()));
    }

    /** 화면 갱신과 승패 판정은 Swing EDT에서 처리한다. */
    private void refresh() {
        if (!running) return;

        // 대전 화면을 벗어나면 게임 스레드 정지. 대전 중 연 설정 화면은 벗어난 것으로 보지 않는다.
        if (!app.isInBattle()) {
            stop();
            return;
        }

        PlayerSnapshot left = p1.snapshot();
        PlayerSnapshot right = p2.snapshot();

        screen.render(left, right);

        boolean timeUp = false;

        if (mode.isTimeLimited()) {
            long now = paused ? pausedAt : System.nanoTime();
            long elapsed = TimeUnit.NANOSECONDS.toMillis(now - startedAt);

            long remaining = BattleRules.remainingMillis(
                    BattleRules.DEFAULT_TIME_LIMIT_MILLIS, elapsed);

            screen.setRemainingMillis(remaining);
            timeUp = remaining == 0;
        }

        BattleOutcome outcome = BattleRules.decide(left, right, timeUp);

        if (outcome.isFinished()) {
            finish(outcome);
        }
    }

    /** 두 플레이어를 일시정지하고 대전 메뉴를 연다. */
    private void openMenu() {
        if (!running || paused) return;
        pause();
        screen.showMenu();
    }

    /** 메뉴의 "게임으로 돌아가기"나 Esc로 메뉴를 닫고 대전을 이어 간다. */
    private void resumeFromMenu() {
        screen.hideMenu();
        escapePressed = false;
        if (running && paused) resume();
    }

    /** 두 플레이어의 게임을 동시에 일시정지하거나 재개한다. */
    public void togglePause() {
        if (!running) return;

        if (!paused) pause();
        else resume();
    }

    private void pause() {
        paused = true;
        pausedAt = System.nanoTime();

        thread1.pause();
        thread2.pause();
    }

    private void resume() {
        startedAt += System.nanoTime() - pausedAt;
        paused = false;

        thread1.resume();
        thread2.resume();
    }

    /** 컴퓨터가 다음 키 하나를 고르고 P2 스레드에 넘긴다. 일시정지 중에는 고르지 않는다. */
    private void playComputerTurn() {
        if (!running || paused || computer == null) return;
        // 지금 낙하 속도를 함께 넘겨, 키를 다 누르기 전에 블록이 굳어 버리는 자리를 피하게 한다.
        GameAction action = computer.nextAction(p2.snapshot(), p2.gravityIntervalMillis());
        if (action != null) thread2.submit(action);
    }

    /** 컴퓨터가 키를 누르는 간격. 사람처럼 0.5~1초 사이이며 난이도가 높을수록 빠르다. */
    static int computerDelayMillis(Difficulty difficulty) {
        return switch (difficulty) {
            case EASY -> COMPUTER_EASY_MILLIS;
            case NORMAL -> COMPUTER_NORMAL_MILLIS;
            case HARD -> COMPUTER_HARD_MILLIS;
        };
    }

    boolean isAgainstComputer() {
        return computer != null;
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isPaused() {
        return paused;
    }

    /** 대전 종료 및 결과 표시 */
    private void finish(BattleOutcome outcome) {
        BattleMode finishedMode = mode;
        boolean againstComputer = computer != null;

        stop();

        screen.setStatusMessage(null, false);

        screen.showResult(outcome,
                "다시 하기", againstComputer
                        ? () -> app.startComputerBattle(finishedMode)
                        : () -> app.startLocalBattle(finishedMode),
                "시작 메뉴", app::showStartMenu);
    }

    /** 타이머와 두 플레이어의 게임 스레드를 정지한다. */
    public void stop() {
        running = false;
        paused = false;
        escapePressed = false;

        timer.stop();
        computerTimer.stop();

        if (thread1 != null) thread1.stop();
        if (thread2 != null) thread2.stop();

        if (screen != null) screen.clearKeys();
    }
}