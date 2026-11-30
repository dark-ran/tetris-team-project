package tetris.app;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tetris.game.CenteredPieceSpawnPolicy;
import tetris.game.GameEngine;
import tetris.game.GameMode;
import tetris.loop.GameLoop;
import tetris.piece.PieceQueue;
import tetris.piece.PieceType;
import tetris.piece.Tetromino;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreRepository;
import tetris.settings.SettingsRepository;
import tetris.settings.SettingsService;
import tetris.ui.GameScreen;
import tetris.ui.SettingsScreen;

class ModifierKeyModeCompatibilityTest {
    @TempDir Path directory;

    @ParameterizedTest
    @MethodSource("cases")
    void captureSaveReloadAndGameplayUseTheSamePhysicalKey(GameMode mode, int code, int mask)
            throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SettingsRepository repository = new SettingsRepository(directory.resolve("settings"));
            SettingsService settings = new SettingsService(repository);
            GameEngine engine = new GameEngine(
                    () -> PieceQueue.generatedBy(() -> new Tetromino(PieceType.I), 1),
                    new CenteredPieceSpawnPolicy());
            GameLoop loop = new GameLoop() { @Override public void start() {} };
            AppController app = new AppController(() -> {}, engine, loop, null, null,
                    new ScoreBoardService(new ScoreRepository(directory.resolve("scores"))), settings, null);
            try {
                app.start();
                app.showSettings();
                SettingsScreen editor = tree(app.view()).filter(SettingsScreen.class::isInstance)
                        .map(SettingsScreen.class::cast).findFirst().orElseThrow();
                JButton left = tree(editor).filter(JButton.class::isInstance).map(JButton.class::cast)
                        .filter(button -> "←".equals(button.getText())).findFirst().orElseThrow();
                left.doClick(0);
                KeyEvent captured = new KeyEvent(left, KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                        mask, code, KeyEvent.CHAR_UNDEFINED);
                for (var listener : left.getKeyListeners()) listener.keyPressed(captured);
                tree(editor).filter(JButton.class::isInstance).map(JButton.class::cast)
                        .filter(button -> "설정 저장".equals(button.getText())).findFirst().orElseThrow().doClick(0);
                assertEquals(code, new SettingsService(repository).current().keyBindings().get("LEFT"));
                app.closeSettings();
                app.startGame(mode);
                GameScreen game = tree(app.view()).filter(GameScreen.class::isInstance)
                        .map(GameScreen.class::cast).findFirst().orElseThrow();
                invoke(game, code, mask);
                assertEquals(2, engine.state().currentColumn());
                invoke(game, KeyEvent.VK_RIGHT, mask | InputEvent.SHIFT_DOWN_MASK);
                assertEquals(3, engine.state().currentColumn());
                invoke(game, KeyEvent.VK_ESCAPE, mask);
                assertEquals(AppState.GAME_MENU, app.state());
                app.resumeGame();
                assertEquals(AppState.GAME, app.state());
                assertEquals(mode, engine.state().mode());
            } finally { app.exit(); }
        });
    }

    static Stream<Arguments> cases() {
        int[][] keys = {{KeyEvent.VK_SHIFT, InputEvent.SHIFT_DOWN_MASK},
                {KeyEvent.VK_CONTROL, InputEvent.CTRL_DOWN_MASK}, {KeyEvent.VK_ALT, InputEvent.ALT_DOWN_MASK},
                {KeyEvent.VK_META, InputEvent.META_DOWN_MASK}, {KeyEvent.VK_ALT_GRAPH, InputEvent.ALT_GRAPH_DOWN_MASK}};
        return Stream.of(GameMode.values()).flatMap(mode -> Stream.of(keys)
                .map(key -> Arguments.of(mode, key[0], key[1])));
    }

    private static void invoke(GameScreen screen, int code, int mask) {
        KeyStroke stroke = KeyStroke.getKeyStrokeForEvent(new KeyEvent(screen, KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), mask, code, KeyEvent.CHAR_UNDEFINED));
        Object action = screen.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(stroke);
        assertNotNull(action);
        screen.getActionMap().get(action).actionPerformed(new ActionEvent(screen, 0, "modifier"));
    }

    private static Stream<Component> tree(Component root) {
        return root instanceof Container parent ? Stream.concat(Stream.of(root),
                Stream.of(parent.getComponents()).flatMap(ModifierKeyModeCompatibilityTest::tree)) : Stream.of(root);
    }
}
