package tetris.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tetris.game.BattleMode;
import tetris.game.GameEngine;
import tetris.loop.GameLoop;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreRepository;
import tetris.settings.SettingsRepository;
import tetris.settings.SettingsService;

class BattleControllerTest {
    @TempDir Path directory;
    private AppController app;
    private BattleController controller;
    private SettingsService settings;

    private void open() throws Exception {
        open(BattleMode.NORMAL);
    }

    private void open(BattleMode mode) throws Exception {
        onEdt(() -> {
            settings = new SettingsService(new SettingsRepository(directory.resolve("settings.properties")));
            app = new AppController(() -> { }, new GameEngine(), new GameLoop(), null, null,
                    new ScoreBoardService(new ScoreRepository(directory.resolve("scores"))), settings, null);
            app.start();
            controller = new BattleController(app, settings);
            app.startLocalBattle(mode);
            return null;
        });
    }

    @AfterEach
    void close() throws Exception {
        onEdt(() -> {
            if (controller != null) controller.stop();
            if (app != null) app.exit();
            return null;
        });
    }

    @Test
    void escOpensTheSharedMenuAndSettingsKeepTheMatchAlive() throws Exception {
        open();
        onEdt(() -> {
            assertTrue(controller.isRunning());
            assertNotNull(keyAction(KeyEvent.VK_A), "P1 default key");
            pressEsc();
            assertTrue(controller.isPaused());
            assertTrue(app.battleScreen().isMenuVisible());
            click("설정");
            assertEquals(AppState.SETTINGS, app.state());
            return null;
        });
        // 설정 화면에 머무는 동안 갱신 타이머가 여러 번 돌아도 대전은 유지된다.
        Thread.sleep(300);
        onEdt(() -> {
            assertTrue(controller.isRunning(), "Opening settings must not end the match");
            assertTrue(controller.isPaused());
            app.closeSettings();
            assertEquals(AppState.BATTLE, app.state());
            assertTrue(app.battleScreen().isMenuVisible());
            return null;
        });
    }

    @Test
    void changedPlayerKeysApplyOnResumeAndEscWorksAgain() throws Exception {
        open();
        onEdt(() -> {
            pressEsc();
            click("설정");
            captureKey("A", KeyEvent.VK_J);
            captureKey("Enter", KeyEvent.VK_K);
            click("설정 저장");
            SettingsService reloaded = new SettingsService(
                    new SettingsRepository(directory.resolve("settings.properties")));
            assertEquals(KeyEvent.VK_J, reloaded.current().p1KeyBindings().get("LEFT"));
            assertEquals(KeyEvent.VK_K, reloaded.current().p2KeyBindings().get("HARD_DROP"));
            app.closeSettings();
            assertNull(keyAction(KeyEvent.VK_J), "New key is applied only after resuming");
            click("게임으로 돌아가기");
            assertFalse(controller.isPaused());
            assertFalse(app.battleScreen().isMenuVisible());
            assertNotNull(keyAction(KeyEvent.VK_J));
            assertNull(keyAction(KeyEvent.VK_A));
            assertNotNull(keyAction(KeyEvent.VK_K));
            assertNull(keyAction(KeyEvent.VK_ENTER));
            // 메뉴를 버튼으로 닫은 뒤에도 첫 Esc가 다시 일시정지를 연다.
            pressEsc();
            assertTrue(controller.isPaused());
            assertTrue(app.battleScreen().isMenuVisible());
            return null;
        });
    }

    @Test
    void menuStartButtonLeavesTheMatch() throws Exception {
        open();
        onEdt(() -> {
            pressEsc();
            click("시작 메뉴로 이동");
            assertEquals(AppState.START_MENU, app.state());
            return null;
        });
        Thread.sleep(200);
        onEdt(() -> {
            assertFalse(controller.isRunning());
            return null;
        });
    }

    @ParameterizedTest
    @EnumSource(BattleMode.class)
    void topOutShowsResultAndRematchRestartsTheSameMode(BattleMode mode) throws Exception {
        open(mode);
        onEdt(() -> {
            for (int count = 0; count < 50; count++) {
                key(KeyEvent.VK_F, false);
                key(KeyEvent.VK_F, true);
            }
            return null;
        });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!onEdt(() -> app.battleScreen().isResultVisible())
                && System.nanoTime() < deadline) Thread.sleep(10);
        onEdt(() -> {
            assertTrue(app.battleScreen().isResultVisible());
            assertFalse(controller.isRunning());
            click("다시 하기");
            assertTrue(controller.isRunning());
            assertFalse(app.battleScreen().isResultVisible());
            assertFalse(app.battleScreen().isMenuVisible());
            assertTrue(tree(app.battleScreen()).filter(javax.swing.JLabel.class::isInstance)
                    .map(javax.swing.JLabel.class::cast).anyMatch(label -> mode.toString().equals(label.getText())));
            pressEsc();
            assertTrue(controller.isPaused());
            return null;
        });
    }

    private Object keyAction(int keyCode) {
        return app.battleScreen().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(keyCode, 0, false));
    }

    private void pressEsc() {
        key(KeyEvent.VK_ESCAPE, false);
    }

    private void key(int code, boolean release) {
        Object name = app.battleScreen().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(code, 0, release));
        assertNotNull(name);
        app.battleScreen().getActionMap().get(name)
                .actionPerformed(new ActionEvent(app.battleScreen(), 0, "esc"));
    }

    private void click(String label) {
        button(label).doClick(0);
    }

    private void captureKey(String label, int code) {
        JButton key = button(label);
        key.doClick(0);
        KeyEvent event = new KeyEvent(key, KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED);
        for (var listener : key.getKeyListeners()) listener.keyPressed(event);
    }

    private JButton button(String label) {
        return tree(app.view()).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> button.isShowing() || isVisibleChain(button))
                .filter(button -> label.equals(button.getText())).findFirst().orElseThrow();
    }

    private static boolean isVisibleChain(Component component) {
        for (Component c = component; c != null; c = c.getParent()) {
            if (!c.isVisible()) return false;
        }
        return true;
    }

    private static Stream<Component> tree(Component root) {
        if (root instanceof Container container) {
            return Stream.concat(Stream.of(root), Stream.of(container.getComponents()).flatMap(BattleControllerTest::tree));
        }
        return Stream.of(root);
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }
}
