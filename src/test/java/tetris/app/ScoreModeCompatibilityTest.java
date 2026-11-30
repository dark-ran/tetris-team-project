package tetris.app;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tetris.game.BattleMode;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.GameEngine;
import tetris.game.GameState;
import tetris.game.PieceSpawnPolicy;
import tetris.game.PlayerSession;
import tetris.loop.GameLoop;
import tetris.piece.ItemType;
import tetris.piece.PieceQueue;
import tetris.piece.PieceType;
import tetris.piece.Tetromino;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreRepository;
import tetris.settings.SettingsRepository;
import tetris.settings.SettingsService;

/** 같은 행동 순서에서 1인·대전의 점수·진행·재시작 규칙이 일치하는지 확인한다. */
class ScoreModeCompatibilityTest {
    @TempDir Path directory;

    private record Scenario(Tetromino piece, int[] columns, int drops, long score, int rows) { }

    @ParameterizedTest @MethodSource("cases")
    void singleAndBattleKeepScoringSpeedPauseAndRestartBehavior(
            BattleMode mode, Difficulty difficulty, Scenario scenario) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GameEngine single = engine(scenario);
            GameEngine battle = engine(scenario);
            SettingsService settings = new SettingsService(new SettingsRepository(directory.resolve("settings")));
            settings.update(settings.current().withDifficulty(difficulty));
            GameLoop loop = new GameLoop() { @Override public void start() {} };
            AppController app = new AppController(() -> {}, single, loop, ignored -> {}, ignored -> {},
                    new ScoreBoardService(new ScoreRepository(directory.resolve("scores"))), settings, ignored -> {});
            PlayerSession session = new PlayerSession(battle);
            try {
                app.startGame(mode.gameMode());
                session.start(mode, difficulty);
                for (int drop = 1; drop <= scenario.drops(); drop++) {
                    for (GameAction action : new GameAction[] {GameAction.TICK, GameAction.DOWN, GameAction.HARD_DROP}) {
                        app.handleAction(action);
                        session.apply(action);
                        assertSameProgress(app, single.state(), battle.state(), session);
                    }
                    if (drop == 5) {
                        long score = single.state().score();
                        app.pauseGame();
                        session.apply(GameAction.TOGGLE_PAUSE);
                        app.handleAction(GameAction.HARD_DROP);
                        session.apply(GameAction.HARD_DROP);
                        assertEquals(score, single.state().score());
                        assertSameProgress(app, single.state(), battle.state(), session);
                        app.resumeGame();
                        session.apply(GameAction.TOGGLE_PAUSE);
                    }
                }
                assertEquals(scenario.score(), single.state().score());
                assertEquals(scenario.rows(), single.state().totalClearedRows());
                if (scenario.drops() == 30) {
                    assertEquals(4, single.state().level());
                    assertEquals(switch (difficulty) {
                        case EASY -> 760L;
                        case NORMAL -> 700L;
                        case HARD -> 640L;
                    }, app.snapshot().gravityIntervalMillis());
                }
                app.restartGame();
                session.start(mode, difficulty);
                assertSameProgress(app, single.state(), battle.state(), session);
                assertEquals(0, single.state().score());
                assertEquals(1, single.state().level());
                assertEquals(1000, app.snapshot().gravityIntervalMillis());
            } finally { app.exit(); }
        });
    }

    private static Stream<Arguments> cases() {
        Scenario normal = new Scenario(new Tetromino(PieceType.O), new int[] {0, 2, 4, 6, 8}, 30, 2718, 12);
        return Stream.of(Difficulty.values()).flatMap(difficulty -> Stream.concat(
                Stream.of(BattleMode.values()).map(mode -> Arguments.of(mode, difficulty, normal)),
                Stream.of(
                        new Scenario(new Tetromino(PieceType.O).withItem(ItemType.GOLDEN),
                                new int[] {0, 2, 4, 6, 8}, 15, 4878, 6),
                        new Scenario(Tetromino.singleCell(), new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9}, 10, 309, 1),
                        new Scenario(Tetromino.weight(), new int[] {0}, 10, 0, 0),
                        new Scenario(Tetromino.bomb(), new int[] {3}, 10, 0, 0))
                        .map(scenario -> Arguments.of(BattleMode.ITEM, difficulty, scenario))));
    }

    private static GameEngine engine(Scenario scenario) {
        AtomicInteger index = new AtomicInteger();
        PieceSpawnPolicy spawn = new PieceSpawnPolicy() {
            @Override public int startingRow(Tetromino piece) { return 0; }
            @Override public int startingColumn(Tetromino piece) {
                return scenario.columns()[index.getAndIncrement() % scenario.columns().length];
            }
        };
        return new GameEngine(() -> {
            index.set(0);
            return PieceQueue.generatedBy(scenario::piece, 1);
        }, spawn, piece -> piece);
    }

    private static void assertSameProgress(AppController app, GameState single, GameState battle,
            PlayerSession session) {
        assertEquals(single.score(), battle.score());
        assertEquals(single.level(), battle.level());
        assertEquals(single.totalClearedRows(), battle.totalClearedRows());
        assertEquals(single.spawnedPieces(), battle.spawnedPieces());
        assertEquals(single.phase(), battle.phase());
        assertEquals(single.currentRow(), battle.currentRow());
        assertEquals(single.currentColumn(), battle.currentColumn());
        assertArrayEquals(single.board().snapshot(), battle.board().snapshot());
        assertEquals(app.snapshot().gravityIntervalMillis(), session.gravityIntervalMillis());
    }
}
