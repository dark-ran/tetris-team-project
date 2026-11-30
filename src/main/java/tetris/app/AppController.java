package tetris.app;

import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Window;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import tetris.game.BattleMode;
import tetris.game.GameAction;
import tetris.game.Difficulty;
import tetris.game.GameActionResult;
import tetris.game.GameEngine;
import tetris.game.GamePhase;
import tetris.game.GameState;
import tetris.game.GameMode;
import tetris.loop.GameLoop;
import tetris.input.InputHandler;
import tetris.input.KeyMapper;
import tetris.rule.ScoreSystem;
import tetris.rule.PieceRules;
import tetris.rule.SpeedSystem;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreEntry;
import tetris.settings.GameSettings;
import tetris.settings.SettingsService;
import tetris.ui.AppTheme;
import tetris.ui.BattleScreen;
import tetris.ui.BattleSelectScreen;
import tetris.ui.GameOverScreen;
import tetris.ui.PlaceholderScreen;
import tetris.ui.GameScreen;
import tetris.ui.ScoreboardScreen;
import tetris.ui.SettingsScreen;
import tetris.ui.StartMenu;
import tetris.ui.WindowSizeConfirmation;
import tetris.ui.WindowSizeConfirmationDialog;

/**
 * 입력·자동 낙하·화면 전환을 연결하고, 엔진 결과에 점수·레벨과 게임오버 후처리를 반영한다.
 * Swing EDT에서 호출을 직렬 처리하므로 입력과 타이머가 동시에 엔진을 변경하지 않는다.
 */
public class AppController {
    static { AppTheme.install(); }

    /** 줄 삭제 연출이 완료될 때까지 자동 낙하를 지연한다. */
    private static final int LINE_CLEAR_PAUSE_MILLIS = 400;

    private final CardLayout layout = new CardLayout();
    private final JPanel view = new JPanel(layout);
    private final Runnable onExit;
    private final StartMenu startMenu;
    private final GameScreen gameScreen;
    private final SettingsScreen settingsScreen;
    private final ScoreboardScreen scoreboardScreen;
    private final GameOverScreen gameOverScreen;
    private final BattleSelectScreen battleSelectScreen;
    private final BattleScreen battleScreen;
    private final JPanel p2pLobbySlot = new JPanel(new java.awt.BorderLayout());
    private final PlaceholderScreen p2pPlaceholder;
    private BiConsumer<BattleMode, BattleScreen> localBattleStarter = (mode, screen) -> { };
    private BiConsumer<BattleMode, BattleScreen> computerBattleStarter = (mode, screen) -> { };
    private Runnable p2pLobbyOnShow;
    private final GameEngine engine;
    private final GameLoop loop;
    private final KeyMapper keyMapper = new KeyMapper();
    private final InputHandler inputHandler = new InputHandler(keyMapper);
    private final LongConsumer intervalUpdater;
    private final Consumer<GameState> renderer;
    private final ScoreBoardService scores;
    private final SettingsService settingsService;
    private final Consumer<GameSettings> settingsApplier;
    private final ScoreSystem scoreSystem = new ScoreSystem();
    private final SpeedSystem speedSystem = new SpeedSystem();

    /** 게임 Pause와 별도로 관리하는 줄 삭제 연출 대기 상태. */
    private final Timer lineClearPauseTimer;
    private boolean waitingForLineClear;

    private AppState state = AppState.START_MENU;
    private long interval = SpeedSystem.INITIAL_INTERVAL_MILLIS;
    private boolean gameOverHandled;
    private boolean awaitingScoreName;
    private ScoreEntry pendingScore;
    private ScoreEntry lastRegisteredScore;
    private GameSettings settings;
    private String persistenceError;
    private boolean settingsFromGame;
    private boolean settingsFromBattle;
    private final WindowSizeConfirmation windowSizeConfirmation;

    public AppController(Runnable onExit) {
        this(onExit, new GameEngine(), null, null, null,
                new ScoreBoardService(), new SettingsService(), null);
    }

    /**
     * 연결된 루프는 생성 직후 정지 상태여야 한다.
     * Tick과 Input은 handleAction으로 전달한다.
     */
    public AppController(Runnable onExit, GameEngine engine, GameLoop loop,
            LongConsumer intervalUpdater, Consumer<GameState> renderer,
            ScoreBoardService scores, SettingsService settingsService,
            Consumer<GameSettings> settingsApplier) {
        this(onExit, engine, loop, intervalUpdater, renderer, scores,
                settingsService, settingsApplier,
                new WindowSizeConfirmationDialog());
    }

    public AppController(Runnable onExit, GameEngine engine, GameLoop loop,
            LongConsumer intervalUpdater, Consumer<GameState> renderer,
            ScoreBoardService scores, SettingsService settingsService,
            Consumer<GameSettings> settingsApplier,
            WindowSizeConfirmation confirmation) {
        requireEdt();

        windowSizeConfirmation = Objects.requireNonNull(confirmation);
        this.onExit = Objects.requireNonNull(onExit);
        this.engine = Objects.requireNonNull(engine);
        this.scores = Objects.requireNonNull(scores);
        this.settingsService = settingsService;
        this.settingsApplier = settingsApplier != null
                ? settingsApplier : this::applySettingsToModules;
        this.loop = loop != null ? loop : new GameLoop();
        this.intervalUpdater = intervalUpdater != null
                ? intervalUpdater : this.loop::setIntervalMillis;

        lineClearPauseTimer = new Timer(
                LINE_CLEAR_PAUSE_MILLIS,
                event -> finishLineClearPause());
        lineClearPauseTimer.setRepeats(false);

        startMenu = register(AppState.START_MENU,
                new StartMenu(this::startGame, () -> startGame(GameMode.ITEM),
                        this::showBattleSelect, this::showP2PLobby,
                        this::showSettings, this::showScoreboard, this::exit));

        battleSelectScreen = register(AppState.BATTLE_SELECT,
                new BattleSelectScreen(this::startLocalBattle, this::startComputerBattle, this::showStartMenu));
        battleScreen = register(AppState.BATTLE, new BattleScreen());
        p2pPlaceholder = new PlaceholderScreen("P2P 대전",
                "네트워크로 연결한 PC 2대에서 대결합니다.", this::showStartMenu);
        p2pLobbySlot.add(p2pPlaceholder);
        register(AppState.P2P_LOBBY, p2pLobbySlot);

        gameScreen = register(AppState.GAME,
                new GameScreen(this::showGameMenu, this::showStartMenu, this::exit));

        settingsScreen = register(AppState.SETTINGS,
                new SettingsScreen(this::closeSettings));

        scoreboardScreen = register(AppState.SCOREBOARD,
                new ScoreboardScreen(this::showStartMenu));

        gameOverScreen = register(AppState.GAME_OVER,
                new GameOverScreen(this::restartGame, this::showScoreboard,
                        this::showStartMenu, this::exit));

        inputHandler.setActionListener(this::handleAction);
        this.loop.setTickListener(() -> handleAction(GameAction.TICK));
        gameScreen.setInputHandler(inputHandler);
        gameScreen.setMenuActions(this::resumeGame, this::showSettings,
                this::showStartMenu, this::exit);
        battleScreen.setMenuActions(battleScreen::hideMenu, this::showSettings,
                this::showStartMenu, this::exit);

        if (settingsService != null) {
            settingsScreen.setOnSaveValues(values -> updateSettings(
                    new GameSettings(values.preset(), values.colorVisionMode(),
                            values.patternsEnabled(), values.keys(),
                            values.difficulty(), values.p1Keys(), values.p2Keys())));

            settingsScreen.setOnWindowSizePreview(this::previewWindowSize);
            settingsScreen.setOnRestoreDefaults(this::restoreDefaultsFromSettingsScreen);
        }

        settingsScreen.setOnResetScores(this::resetScoreboard);
        scoreboardScreen.setOnResetScores(this::resetScoreboard);
        gameOverScreen.setOnRegister(this::registerScore);
        gameOverScreen.setOnSkip(this::skipScoreRegistration);
        gameOverScreen.setOnRetrySave(this::retryScoreSave);
        gameOverScreen.setSaveErrorSupplier(() -> persistenceError);

        this.renderer = renderer != null ? renderer : gameScreen::render;
        persistenceError = scores.loadWarning();
    }

    public JPanel view() { return view; }
    public AppState state() { return state; }

    /** 대전 화면이거나, 대전 중에 연 설정 화면이라 곧 대전으로 돌아올 수 있는 상태인지. */
    public boolean isInBattle() {
        return state == AppState.BATTLE || (state == AppState.SETTINGS && settingsFromBattle);
    }
    public ScoreEntry pendingScore() { requireEdt(); return pendingScore; }

    /** 같은 조회 시점의 게임 상태와 앱 후처리 정보를 UI에 제공한다. */
    public AppState.Snapshot snapshot() {
        requireEdt();
        return new AppState.Snapshot(state, engine.state(), interval,
                scores.highScore(engine.state().mode()),
                awaitingScoreName, lastRegisteredScore,
                settings, persistenceError);
    }

    public void start() {
        requireEdt();
        if (state == AppState.EXIT) return;
        if (settingsService != null) applyCurrentSettings();
        showStartMenu();
    }

    public void showStartMenu() {
        settingsFromGame = false;
        settingsFromBattle = false;
        activate(AppState.START_MENU, startMenu::showScreen);
    }

    /** 시작 메뉴 "대전 모드": 한 PC 2인 대전의 모드 선택 화면으로 이동한다. */
    public void showBattleSelect() {
        settingsFromBattle = false;
        activate(AppState.BATTLE_SELECT, battleSelectScreen::showScreen);
    }

    /**
     * 모드 선택 후 대전 화면으로 이동하고, 등록된 로컬 대전 시작 동작에 모드와 화면을 넘긴다.
     * 화면은 빈 보드로 초기화한 뒤 넘기며, 게임 진행·키 연결·결과 처리는 시작 동작이 맡는다.
     */
    public void startLocalBattle(BattleMode mode) {
        Objects.requireNonNull(mode);
        showBattleScreen(mode, "P1", "P2");
        localBattleStarter.accept(mode, battleScreen);
    }

    /**
     * 대전 화면으로 이동한다. P2P 대전은 이 메서드로 화면만 띄우고 진행은 직접 연결한다.
     * 이전 대전의 결과·키·상태 문구는 지운다.
     */
    public void showBattleScreen(BattleMode mode, String leftName, String rightName) {
        Objects.requireNonNull(mode);
        settingsFromBattle = false;
        battleScreen.hideMenu();
        battleScreen.hideResult();
        battleScreen.clearKeys();
        battleScreen.setMenuActions(battleScreen::hideMenu, this::showSettings,
                this::showStartMenu, this::exit);
        battleScreen.setStatusMessage(null, false);
        battleScreen.setControlsGuide("", "");
        battleScreen.setPlayerNames(leftName, rightName);
        battleScreen.setMode(mode);
        battleScreen.render(null, null);
        activate(AppState.BATTLE, battleScreen::showScreen);
    }

    /** 시작 메뉴 "P2P 대전": 등록된 P2P 화면(없으면 준비 중 화면)으로 이동한다. */
    public void showP2PLobby() {
        settingsFromBattle = false;
        activate(AppState.P2P_LOBBY, () -> {
            if (p2pLobbyOnShow != null) p2pLobbyOnShow.run();
            else p2pPlaceholder.showScreen();
        });
    }

    /** 컴퓨터 대전: P2를 컴퓨터가 조작하는 대전 화면으로 이동하고 등록된 시작 동작을 부른다. */
    public void startComputerBattle(BattleMode mode) {
        Objects.requireNonNull(mode);
        showBattleScreen(mode, "P1", "컴퓨터");
        computerBattleStarter.accept(mode, battleScreen);
    }

    /** 컴퓨터 대전을 실제로 진행하는 동작을 등록한다. */
    public void setComputerBattleStarter(BiConsumer<BattleMode, BattleScreen> starter) {
        computerBattleStarter = Objects.requireNonNull(starter);
    }

    /** 한 PC 2인 대전을 실제로 진행하는 동작을 등록한다. 모드 선택 직후 호출된다. */
    public void setLocalBattleStarter(BiConsumer<BattleMode, BattleScreen> starter) {
        localBattleStarter = Objects.requireNonNull(starter);
    }

    /**
     * P2P 대전 화면을 등록한다. 준비 중 화면 자리를 대신하며, onShow는 화면에 들어올 때마다 호출된다.
     */
    public void setP2PLobby(JComponent lobby, Runnable onShow) {
        Objects.requireNonNull(lobby);
        p2pLobbySlot.removeAll();
        p2pLobbySlot.add(lobby);
        p2pLobbyOnShow = onShow;
        p2pLobbySlot.revalidate();
        p2pLobbySlot.repaint();
    }

    /** 로컬·P2P 대전이 함께 쓰는 대전 화면. */
    public BattleScreen battleScreen() {
        return battleScreen;
    }

    /** 메뉴 복귀 전의 게임을 이어 하지 않고 초기화한다. */
    public void startGame() {
        startGame(GameMode.NORMAL);
    }

    public void restartGame() {
        startGame(engine.state().mode());
    }

    public void startGame(GameMode mode) {
        requireEdt();
        Objects.requireNonNull(mode);
        if (state == AppState.EXIT) return;
        if (!resolvePendingScore()) return;

        cancelLineClearPause();
        loop.stop();
        gameScreen.hideMenu();
        settingsFromGame = false;
        settingsFromBattle = false;

        engine.newGame(mode, settingsService == null
                ? Difficulty.NORMAL : settingsService.current().difficulty());

        gameOverHandled = false;
        awaitingScoreName = false;
        lastRegisteredScore = null;

        updateProgress(0);
        updateLoopInterval();

        activate(AppState.GAME, gameScreen::showScreen);
        renderer.accept(engine.state());

        if (engine.isGameOver()) finishGame();
        else loop.start();
    }

    public void showSettings() {
        requireEdt();
        if (state == AppState.EXIT) return;
        if (state == AppState.GAME) showGameMenu();
        if (state == AppState.BATTLE && !battleScreen.isMenuVisible()) battleScreen.showMenu();
        settingsFromGame = state == AppState.GAME_MENU;
        settingsFromBattle = state == AppState.BATTLE;
        activate(AppState.SETTINGS, settingsScreen::showScreen);
    }

    public void closeSettings() {
        requireEdt();
        if (state != AppState.SETTINGS) return;

        if (settingsFromGame) {
            state = AppState.GAME_MENU;
            layout.show(view, AppState.GAME.name());
            gameScreen.showMenu();
        } else if (settingsFromBattle) {
            settingsFromBattle = false;
            state = AppState.BATTLE;
            layout.show(view, AppState.BATTLE.name());
            battleScreen.showMenu();
        } else {
            showStartMenu();
        }
    }

    public void showGameMenu() {
        requireEdt();

        if (state != AppState.GAME && state != AppState.GAME_MENU) return;

        if (state == AppState.GAME) {
            pauseEngine();
            loop.pause();
            renderer.accept(engine.state());
        }

        state = AppState.GAME_MENU;
        layout.show(view, AppState.GAME.name());
        gameScreen.showMenu();
    }

    public void showScoreboard() {
        activate(AppState.SCOREBOARD, () -> {
            scoreboardScreen.showScreen(scores.allModes(), lastRegisteredScore);
            scoreboardScreen.showMessage(persistenceError);
        });
    }

    public void showGameOver() {
        activate(AppState.GAME_OVER, gameOverScreen::showScreen);
    }

    public void showGameOver(long score) {
        if (score < 0) {
            throw new IllegalArgumentException("score must be nonnegative");
        }
        activate(AppState.GAME_OVER,
                () -> gameOverScreen.showScreen(score));
    }

    /** Input의 GameAction과 루프의 TICK을 동일한 순서로 처리한다. */
    public void handleAction(GameAction action) {
        requireEdt();
        Objects.requireNonNull(action);

        if (state == AppState.EXIT) return;

        // 종료 및 Esc 메뉴는 애니메이션 중에도 허용한다.
        if (action == GameAction.QUIT) {
            exit();
            return;
        }

        if (action == GameAction.TOGGLE_PAUSE) {
            if (state == AppState.GAME) showGameMenu();
            else if (state == AppState.GAME_MENU) resumeGame();
            return;
        }

        if (state != AppState.GAME) return;

        // 줄 삭제 연출 중에는 입력과 자동 낙하를 무시한다.
        if (waitingForLineClear) return;

        GameState before = engine.state();
        GameActionResult result = engine.apply(action);

        boolean awardsScore = before.currentPiece() != null
                && PieceRules.forPiece(before.currentPiece()).awardsScore();

        long gained = awardsScore
                ? (long) scoreSystem.onDrop(
                        result.droppedRows(),
                        interval < SpeedSystem.INITIAL_INTERVAL_MILLIS)
                  + scoreSystem.onLineClear(
                        result.clearedRows(),
                        result.lineScoreMultiplier())
                : 0;

        updateProgress(Math.addExact(before.score(), gained));

        if (result.currentPhase() == GamePhase.PAUSED
                && result.previousPhase() == GamePhase.RUNNING) {
            loop.pause();
        }

        if (result.currentPhase() == GamePhase.RUNNING
                && result.previousPhase() == GamePhase.PAUSED) {
            loop.resume();
        }

        // 게임 상태를 먼저 렌더링한 뒤 줄 삭제 연출 대기를 시작한다.
        renderer.accept(engine.state());

        if (result.becameGameOver()) {
            finishGame();
        } else if (result.clearedRows() > 0) {
            beginLineClearPause();
        }
    }

    /**
     * 실제 게임 화면에서만 짧은 대기를 시작한다.
     * 창을 열지 않는 기존 단위 테스트는 대기하지 않는다.
     */
    private void beginLineClearPause() {
        if (!gameScreen.isShowing()) return;

        waitingForLineClear = true;
        loop.pause();
        lineClearPauseTimer.restart();
    }

    /** 연출 종료 시 정상적인 게임 진행 상태라면 자동 낙하를 재개한다. */
    private void finishLineClearPause() {
        waitingForLineClear = false;

        if (state != AppState.GAME) return;
        if (engine.state().phase() != GamePhase.RUNNING) return;

        loop.resume();
    }

    /** 재시작·메뉴 복귀·종료 시 이전 대기 상태를 제거한다. */
    private void cancelLineClearPause() {
        lineClearPauseTimer.stop();
        waitingForLineClear = false;
    }

    public void pauseGame() {
        showGameMenu();
    }

    public void resumeGame() {
        requireEdt();

        if (state != AppState.GAME_MENU
                || engine.state().phase() != GamePhase.PAUSED) {
            return;
        }

        engine.apply(GameAction.TOGGLE_PAUSE);
        state = AppState.GAME;
        gameScreen.hideMenu();
        layout.show(view, AppState.GAME.name());
        renderer.accept(engine.state());

        // 줄 삭제 대기 중이라면 타이머가 종료될 때까지 기다린다.
        if (!waitingForLineClear) {
            loop.resume();
        }
    }

    /** 점수는 앱이 계산하고 누적 생성·삭제 수는 엔진이 관리한다. */
    private void updateProgress(long score) {
        GameState current = engine.state();

        engine.updateScoreAndLevel(
                score,
                speedSystem.level(
                        current.spawnedPieces(),
                        current.totalClearedRows()));

        long nextInterval = speedSystem.gravityIntervalMillis(
                current.spawnedPieces(),
                current.totalClearedRows(),
                engine.difficulty());

        if (nextInterval != interval) {
            interval = nextInterval;
            updateLoopInterval();
        }
    }

    private void updateLoopInterval() {
        intervalUpdater.accept(interval);
    }

    /** 한 게임당 한 번만 게임오버를 처리한다. */
    private void finishGame() {
        if (gameOverHandled) return;

        gameOverHandled = true;
        cancelLineClearPause();
        loop.stop();

        awaitingScoreName = scores.qualifies(
                engine.state().score(),
                engine.state().mode());

        GameMode mode = engine.state().mode();
        activate(AppState.GAME_OVER,
                () -> gameOverScreen.showScreen(
                        engine.state().score(),
                        awaitingScoreName,
                        mode,
                        scores.top(mode)));
    }

    public void registerScore(String name) {
        requireEdt();
        if (state == AppState.EXIT || !awaitingScoreName) return;

        if (pendingScore == null) {
            pendingScore = new ScoreEntry(
                    name, engine.state().score(), engine.state().mode(), engine.difficulty());
        }

        retryScoreSave();
    }

    public boolean retryScoreSave() {
        requireEdt();
        if (state == AppState.EXIT) return false;
        if (pendingScore == null) return true;

        try {
            ScoreEntry entry = pendingScore;
            scores.register(entry.name(), entry.score(), entry.mode(), entry.difficulty());

            persistenceError = null;
            lastRegisteredScore = entry;
            pendingScore = null;
            awaitingScoreName = false;

            showScoreboard();
            return true;
        } catch (UncheckedIOException ex) {
            persistenceError = ex.getMessage();
            gameOverScreen.showSaveError(persistenceError);
            return false;
        }
    }

    private boolean resolvePendingScore() {
        return pendingScore == null || retryScoreSave();
    }

    public void skipScoreRegistration() {
        requireEdt();
        if (state == AppState.EXIT) return;
        if (pendingScore != null) return;

        awaitingScoreName = false;
        showScoreboard();
    }

    /** 저장소와 화면의 기록을 함께 초기화한다. */
    public boolean resetScoreboard() {
        requireEdt();
        if (state == AppState.EXIT) return false;

        if (!resolvePendingScore()) {
            showScoreResetMessage(
                    "기록 저장에 실패하여 초기화하지 못했습니다: " + persistenceError);
            return false;
        }

        try {
            scores.reset();
            persistenceError = null;
            lastRegisteredScore = null;
            scoreboardScreen.clearRecords();
            showScoreResetMessage("기록을 초기화했습니다.");
            return true;
        } catch (UncheckedIOException ex) {
            persistenceError = ex.getMessage();
            showScoreResetMessage(
                    "기록을 초기화하지 못했습니다: " + persistenceError);
            return false;
        }
    }

    public void resetScores() {
        resetScoreboard();
    }

    private void showScoreResetMessage(String message) {
        settingsScreen.showMessage(message);
        scoreboardScreen.showMessage(message);
    }

    public void updateSettings(GameSettings next) {
        requireEdt();
        if (state == AppState.EXIT) return;

        requireSettingsService().update(Objects.requireNonNull(next));
        applyCurrentSettings();
    }

    public void restoreDefaultSettings() {
        requireEdt();
        if (state == AppState.EXIT) return;

        requireSettingsService().restoreDefaults();
        applyCurrentSettings();
    }

    private SettingsService requireSettingsService() {
        if (settingsService == null) {
            throw new IllegalStateException(
                    "SettingsService connection is required");
        }
        return settingsService;
    }

    private void applyCurrentSettings() {
        applySettings(Objects.requireNonNull(requireSettingsService().current()));
    }

    private void applySettings(GameSettings next) {
        if (state == AppState.EXIT || settings == next) return;

        settingsApplier.accept(Objects.requireNonNull(next));
        settings = next;
    }

    private void applySettingsToModules(GameSettings next) {
        keyMapper.updateBindings(next.keyBindings());
        gameScreen.applySettings(next);
        battleScreen.setAppearance(next.colorVisionMode(), next.piecePatternsEnabled());
        settingsScreen.showSettings(next);
        gameScreen.render(engine.state());
        resizeWindow(next.windowDimension());
    }

    private boolean previewWindowSize(int preset) {
        GameSettings current = requireSettingsService().current();
        SettingsScreen.Values draft = settingsScreen.values();

        if (!confirmAndSaveWindowSize(
                current.withWindowSizePreset(preset))) {
            return false;
        }

        settingsScreen.showValues(draft);
        return true;
    }

    private void restoreDefaultsFromSettingsScreen() {
        GameSettings defaults = GameSettings.defaultSettings();

        if (requireSettingsService().current().windowSizePreset()
                == defaults.windowSizePreset()) {
            restoreDefaultSettings();
        } else if (!confirmAndSaveWindowSize(defaults)) {
            settingsScreen.showMessage(
                    "기본값 복구를 취소했습니다. 이전 창 크기를 유지합니다.");
        }
    }

    private boolean confirmAndSaveWindowSize(GameSettings next) {
        Window window = SwingUtilities.getWindowAncestor(view);
        Dimension previous = window != null
                ? window.getSize() : view.getPreferredSize();
        Dimension proposed = next.windowDimension();

        resizeWindow(proposed);

        try {
            if (!windowSizeConfirmation.confirm(
                    view, new Dimension(previous), new Dimension(proposed))) {
                resizeWindow(previous);
                return false;
            }

            updateSettings(next);
            return true;
        } catch (RuntimeException ex) {
            resizeWindow(previous);
            throw ex;
        }
    }

    private void resizeWindow(Dimension dimension) {
        Window window = SwingUtilities.getWindowAncestor(view);

        if (window != null) window.setSize(dimension);
        else view.setPreferredSize(dimension);

        view.revalidate();
    }

    public void exit() {
        requireEdt();
        if (state == AppState.EXIT) return;

        if (!resolvePendingScore()) return;

        cancelLineClearPause();
        loop.stop();
        pauseEngine();

        state = AppState.EXIT;
        awaitingScoreName = false;
        onExit.run();
    }

    private void pauseEngine() {
        if (engine.state().phase() == GamePhase.RUNNING) {
            engine.apply(GameAction.TOGGLE_PAUSE);
        }
    }

    private <T extends JComponent> T register(AppState screen, T panel) {
        view.add(panel, screen.name());
        return panel;
    }

    private void activate(AppState next, Runnable onShow) {
        requireEdt();
        if (state == AppState.EXIT) return;

        if (next != AppState.GAME
                && !(next == AppState.SETTINGS && (settingsFromGame || settingsFromBattle))) {
            cancelLineClearPause();
            loop.stop();
            pauseEngine();
        }

        state = next;
        layout.show(view, next.name());
        onShow.run();
    }

    private static void requireEdt() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException(
                    "AppController must be used on the Swing EDT");
        }
    }
}
