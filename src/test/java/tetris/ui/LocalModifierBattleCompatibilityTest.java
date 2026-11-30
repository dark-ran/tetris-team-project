package tetris.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tetris.app.AppController;
import tetris.app.BattleController;
import tetris.game.BattleMode;
import tetris.game.GameEngine;
import tetris.loop.GameLoop;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreRepository;
import tetris.settings.SettingsRepository;
import tetris.settings.SettingsService;

class LocalModifierBattleCompatibilityTest {
    @TempDir Path directory;

    @ParameterizedTest @EnumSource(BattleMode.class)
    void bothPlayersCanPressAndReleaseDifferentModifiersWithoutStuckMovement(BattleMode mode)
            throws Exception {
        AppController[] app = new AppController[1];
        BattleController[] controller = new BattleController[1];
        int[] before = new int[2];
        try {
            SwingUtilities.invokeAndWait(() -> {
                SettingsService settings = new SettingsService(new SettingsRepository(directory.resolve("settings")));
                settings.setBattleKeyBindings(Map.of("LEFT", KeyEvent.VK_SHIFT),
                        Map.of("RIGHT", KeyEvent.VK_CONTROL));
                app[0] = new AppController(() -> {}, new GameEngine(), new GameLoop(), null, null,
                        new ScoreBoardService(new ScoreRepository(directory.resolve("scores"))), settings, null);
                controller[0] = new BattleController(app[0], settings);
                app[0].start();
                app[0].startLocalBattle(mode);
                BattleScreen screen = app[0].battleScreen();
                before[0] = screen.leftPanel().board().snapshot().currentPiece().column();
                before[1] = screen.rightPanel().board().snapshot().currentPiece().column();
                key(screen, KeyEvent.VK_SHIFT, InputEvent.SHIFT_DOWN_MASK, false);
                key(screen, KeyEvent.VK_CONTROL, InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK, false);
                key(screen, KeyEvent.VK_SHIFT, InputEvent.CTRL_DOWN_MASK, true);
                key(screen, KeyEvent.VK_CONTROL, 0, true);
            });
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            boolean[] ready = {false};
            do {
                SwingUtilities.invokeAndWait(() -> {
                    BattleScreen screen = app[0].battleScreen();
                    ready[0] = screen.leftPanel().board().snapshot().currentPiece().column() == before[0] - 1
                            && screen.rightPanel().board().snapshot().currentPiece().column() == before[1] + 1;
                });
                if (!ready[0]) Thread.sleep(10);
            } while (!ready[0] && System.nanoTime() < deadline);
            assertTrue(ready[0]);
            Thread.sleep(220);
            SwingUtilities.invokeAndWait(() -> {
                BattleScreen screen = app[0].battleScreen();
                assertEquals(before[0] - 1, screen.leftPanel().board().snapshot().currentPiece().column());
                assertEquals(before[1] + 1, screen.rightPanel().board().snapshot().currentPiece().column());
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (controller[0] != null) controller[0].stop();
                if (app[0] != null) app[0].exit();
            });
        }
    }

    private static void key(BattleScreen screen, int code, int mask, boolean released) {
        GameplayModifierKeyTest.invoke(screen, JComponent.WHEN_IN_FOCUSED_WINDOW, code, mask, released);
    }
}
