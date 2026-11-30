package tetris.app;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tetris.game.CenteredPieceSpawnPolicy;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.GameEngine;
import tetris.game.GameMode;
import tetris.game.GamePhase;
import tetris.loop.GameLoop;
import tetris.piece.PieceQueue;
import tetris.piece.PieceType;
import tetris.piece.Tetromino;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreRepository;
import tetris.settings.SettingsRepository;
import tetris.settings.SettingsService;

class RotationModeCompatibilityTest {
    @TempDir Path directory;

    @ParameterizedTest
    @MethodSource("modesAndDifficulties")
    void rotationAndWallKicksKeepScoringPauseAndRestartCorrect(GameMode mode, Difficulty difficulty)
            throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GameEngine engine = new GameEngine(
                    () -> PieceQueue.generatedBy(() -> new Tetromino(PieceType.I), 1),
                    new CenteredPieceSpawnPolicy());
            SettingsService settings = new SettingsService(new SettingsRepository(directory.resolve("settings")));
            settings.update(settings.current().withDifficulty(difficulty));
            GameLoop loop = new GameLoop() { @Override public void start() { } };
            AppController app = new AppController(() -> {}, engine, loop, null, null,
                    new ScoreBoardService(new ScoreRepository(directory.resolve("scores"))), settings, null);
            try {
                app.startGame(mode);
                assertEquals(difficulty, engine.difficulty());
                assertEquals(-1, engine.state().currentRow());
                app.handleAction(GameAction.ROTATE_CLOCKWISE);
                assertEquals(1, engine.state().currentPiece().rotationState());
                assertEquals(0, engine.state().currentRow());
                assertEquals(3, engine.state().currentColumn());
                for (int i = 0; i < 4; i++) app.handleAction(GameAction.RIGHT);
                assertEquals(7, engine.state().currentColumn());
                app.handleAction(GameAction.ROTATE_CLOCKWISE);
                assertEquals(2, engine.state().currentPiece().rotationState());
                assertEquals(6, engine.state().currentColumn());
                assertEquals(0, engine.state().score());
                app.showGameMenu();
                app.handleAction(GameAction.ROTATE_CLOCKWISE);
                assertEquals(2, engine.state().currentPiece().rotationState());
                assertEquals(GamePhase.PAUSED, engine.state().phase());
                app.resumeGame();
                app.handleAction(GameAction.HARD_DROP);
                assertEquals(17, engine.state().score());
                assertEquals(0, engine.state().totalClearedRows());
                for (int column = 6; column < 10; column++) {
                    assertEquals(PieceType.I.cellValue(), engine.state().board().snapshot()[19][column]);
                }
                app.restartGame();
                assertEquals(mode, engine.state().mode());
                assertEquals(0, engine.state().score());
                assertEquals(0, engine.state().currentPiece().rotationState());
                assertArrayEquals(new int[20][10], engine.state().board().snapshot());
            } finally {
                app.exit();
            }
        });
    }

    static Stream<Arguments> modesAndDifficulties() {
        return Stream.of(GameMode.values()).flatMap(mode -> Stream.of(Difficulty.values())
                .map(difficulty -> Arguments.of(mode, difficulty)));
    }
}
