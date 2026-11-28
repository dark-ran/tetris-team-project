package tetris.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.stream.Stream;
import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tetris.game.BattleMode;
import tetris.game.GameEngine;
import tetris.loop.GameLoop;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreRepository;
import tetris.settings.SettingsRepository;
import tetris.settings.SettingsService;
import tetris.ui.BattleScreen;

@DisplayName("한 PC 2인 대전 진행")
class BattleControllerTest {
    @TempDir Path directory;

    private static final class TestLoop extends GameLoop {
        @Override public void start() { }
        @Override public void stop() { }
        @Override public void pause() { }
        @Override public void resume() { }
    }

    private AppController app;
    private BattleController controller;
    private SettingsService settings;

    private void setUp() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            settings = new SettingsService(
                    new SettingsRepository(directory.resolve("settings.properties")));
            app = new AppController(() -> { }, new GameEngine(), new TestLoop(), ignored -> { }, ignored -> { },
                    new ScoreBoardService(new ScoreRepository(directory.resolve("scores.tsv"))),
                    settings, ignored -> { });
            controller = new BattleController(app, settings);
            app.start();
        });
    }

    private static Stream<Component> visibleTree(Component component) {
        if (!component.isVisible()) return Stream.empty();
        Stream<Component> self = Stream.of(component);
        if (component instanceof Container container) {
            return Stream.concat(self, Stream.of(container.getComponents()).flatMap(BattleControllerTest::visibleTree));
        }
        return self;
    }

    private JButton button(String text) {
        return visibleTree(app.view()).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> text.equals(button.getText())).findFirst().orElseThrow();
    }

    private boolean hasLabel(String text) {
        return visibleTree(app.view()).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .anyMatch(label -> text.equals(label.getText()));
    }

    private static void press(BattleScreen screen, int keyCode) {
        Object name = screen.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(keyCode, 0, false));
        Action action = screen.getActionMap().get(name);
        action.actionPerformed(new ActionEvent(screen, ActionEvent.ACTION_PERFORMED, ""));
    }

    /** EDT 밖에서 기다려 50ms 화면 갱신 타이머가 여러 번 돌게 한다. */
    private static void letTimerRun() throws InterruptedException {
        Thread.sleep(200);
    }

    @Test
    @DisplayName("모드를 고르면 두 플레이어가 시작되고 설정한 키 이름으로 조작 안내를 보여준다")
    void startsBattleWithControlsGuide() throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            app.startLocalBattle(BattleMode.NORMAL);
            assertTrue(controller.isRunning());
            assertFalse(controller.isPaused());
            assertTrue(hasLabel("A/D 이동 · S 아래 · W 회전 · F 바로 내리기"));
            assertTrue(hasLabel("←/→ 이동 · ↓ 아래 · ↑ 회전 · Enter 바로 내리기"));
            assertThrows(NullPointerException.class, () -> new BattleController(null, null));
        });
        controller.stop();
    }

    @Test
    @DisplayName("Esc는 두 플레이어를 멈추고 메뉴를 열며, 설정에 다녀와도 대전이 유지된다")
    void escapeOpensMenuAndSettingsKeepBattle() throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            app.startLocalBattle(BattleMode.TIME_LIMIT);
            BattleScreen screen = app.battleScreen();
            press(screen, KeyEvent.VK_ESCAPE);
            assertTrue(controller.isPaused());
            assertTrue(screen.isMenuVisible());

            button("설정").doClick(0);
            assertEquals(AppState.SETTINGS, app.state());
        });
        letTimerRun();
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(controller.isRunning());
            button("돌아가기").doClick(0);
            assertEquals(AppState.BATTLE, app.state());
            assertTrue(app.battleScreen().isMenuVisible());
            assertTrue(controller.isPaused());

            button("게임으로 돌아가기").doClick(0);
            assertFalse(app.battleScreen().isMenuVisible());
            assertFalse(controller.isPaused());
            assertTrue(controller.isRunning());

            // 메뉴가 닫힌 뒤 Esc를 다시 누르면 또 메뉴가 열린다.
            press(app.battleScreen(), KeyEvent.VK_ESCAPE);
            assertTrue(controller.isPaused());
            assertTrue(app.battleScreen().isMenuVisible());
        });
        controller.stop();
    }

    @Test
    @DisplayName("대전 도중 설정에서 키를 바꾸면 진행 중인 판에 바로 적용된다")
    void keyChangeAppliesToCurrentBattle() throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            app.startLocalBattle(BattleMode.NORMAL);
            BattleScreen screen = app.battleScreen();
            press(screen, KeyEvent.VK_ESCAPE);
            button("설정").doClick(0);

            var current = settings.current();
            var p1 = new java.util.LinkedHashMap<>(current.p1KeyBindings());
            p1.put(tetris.game.GameAction.LEFT.name(), KeyEvent.VK_J);
            settings.update(current.withP1KeyBindings(p1));

            InputMap keys = screen.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            assertNotNull(keys.get(KeyStroke.getKeyStroke(KeyEvent.VK_J, 0, false)));
            assertNull(keys.get(KeyStroke.getKeyStroke(KeyEvent.VK_A, 0, false)));
            assertNotNull(keys.get(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0, false)));

            button("돌아가기").doClick(0);
            assertTrue(hasLabel("J/D 이동 · S 아래 · W 회전 · F 바로 내리기"));
            assertTrue(controller.isPaused());

            button("게임으로 돌아가기").doClick(0);
            assertFalse(controller.isPaused());
        });
        controller.stop();
    }

    @Test
    @DisplayName("대전 중이 아닐 때 설정을 바꾸면 대전 화면 키를 건드리지 않는다")
    void keyChangeOutsideBattleIsIgnored() throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            var current = settings.current();
            var p1 = new java.util.LinkedHashMap<>(current.p1KeyBindings());
            p1.put(tetris.game.GameAction.LEFT.name(), KeyEvent.VK_J);
            settings.update(current.withP1KeyBindings(p1));
            assertNull(app.battleScreen().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                    .get(KeyStroke.getKeyStroke(KeyEvent.VK_J, 0, false)));
        });
    }

    @Test
    @DisplayName("메뉴에서 시작 메뉴로 나가면 대전이 멈춘다")
    void leavingToStartMenuStopsBattle() throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            app.startLocalBattle(BattleMode.ITEM);
            press(app.battleScreen(), KeyEvent.VK_ESCAPE);
            button("시작 메뉴로 이동").doClick(0);
            assertEquals(AppState.START_MENU, app.state());
        });
        letTimerRun();
        SwingUtilities.invokeAndWait(() -> assertFalse(controller.isRunning()));
    }

    @Test
    @DisplayName("togglePause는 멈췄다가 다시 이어 가고, 정지 후에는 아무 일도 하지 않는다")
    void togglePauseAndStop() throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            app.startLocalBattle(BattleMode.NORMAL);
            controller.togglePause();
            assertTrue(controller.isPaused());
            controller.togglePause();
            assertFalse(controller.isPaused());

            controller.stop();
            assertFalse(controller.isRunning());
            controller.togglePause();
            assertFalse(controller.isPaused());
        });
    }
}
