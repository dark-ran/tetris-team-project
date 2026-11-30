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
import java.util.concurrent.TimeUnit;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
    @Test
    @DisplayName("설정 화면에서 입력해 저장한 키가 파일에 남고 진행 중인 판에 바로 적용된다")
    void keysCapturedInSettingsAreSavedAndApplied() throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            app.startLocalBattle(BattleMode.NORMAL);
            press(app.battleScreen(), KeyEvent.VK_ESCAPE);
            button("설정").doClick(0);
            captureKey("A", KeyEvent.VK_J);
            captureKey("Enter", KeyEvent.VK_K);
            button("설정 저장").doClick(0);
            SettingsService reloaded = new SettingsService(
                    new SettingsRepository(directory.resolve("settings.properties")));
            assertEquals(KeyEvent.VK_J, reloaded.current().p1KeyBindings().get("LEFT"));
            assertEquals(KeyEvent.VK_K, reloaded.current().p2KeyBindings().get("HARD_DROP"));
            app.closeSettings();
            assertNotNull(keyAction(KeyEvent.VK_J));
            assertNull(keyAction(KeyEvent.VK_A));
            assertNotNull(keyAction(KeyEvent.VK_K));
            assertNull(keyAction(KeyEvent.VK_ENTER));
            button("게임으로 돌아가기").doClick(0);
            assertFalse(controller.isPaused());
            press(app.battleScreen(), KeyEvent.VK_ESCAPE);
            assertTrue(controller.isPaused());
        });
        controller.stop();
    }

    @ParameterizedTest
    @EnumSource(BattleMode.class)
    @DisplayName("한쪽이 쌓여 끝나면 결과를 보여주고, 다시 하기는 같은 모드로 새로 시작한다")
    void topOutShowsResultAndRematchRestartsTheSameMode(BattleMode mode) throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            app.startLocalBattle(mode);
            for (int count = 0; count < 50; count++) {
                key(KeyEvent.VK_F, false);
                key(KeyEvent.VK_F, true);
            }
        });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        boolean[] shown = {false};
        while (System.nanoTime() < deadline) {
            SwingUtilities.invokeAndWait(() -> shown[0] = app.battleScreen().isResultVisible());
            if (shown[0]) break;
            Thread.sleep(10);
        }
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(app.battleScreen().isResultVisible());
            assertFalse(controller.isRunning());
            button("다시 하기").doClick(0);
            assertTrue(controller.isRunning());
            assertFalse(app.battleScreen().isResultVisible());
            assertTrue(hasLabel(mode.toString()));
        });
        controller.stop();
    }

    private Object keyAction(int keyCode) {
        return app.battleScreen().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(keyCode, 0, false));
    }

    private void key(int code, boolean release) {
        BattleScreen screen = app.battleScreen();
        Object name = screen.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(code, 0, release));
        assertNotNull(name);
        screen.getActionMap().get(name).actionPerformed(new ActionEvent(screen, 0, ""));
    }

    private void captureKey(String label, int code) {
        JButton key = button(label);
        key.doClick(0);
        KeyEvent event = new KeyEvent(key, KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED);
        for (var listener : key.getKeyListeners()) listener.keyPressed(event);
    }

    @Test
    @DisplayName("컴퓨터 대전: P2 키는 연결하지 않고, 컴퓨터가 스스로 P2 블록을 움직이며, 일시정지 중에는 멈춘다")
    void computerPlaysSecondPlayer() throws Exception {
        setUp();
        int[] before = new int[1];
        SwingUtilities.invokeAndWait(() -> {
            app.startComputerBattle(BattleMode.NORMAL);
            assertTrue(controller.isAgainstComputer());
            assertNull(keyAction(KeyEvent.VK_LEFT), "P2 키는 연결하지 않는다.");
            assertNotNull(keyAction(KeyEvent.VK_A));
            assertTrue(hasLabel(BattleController.COMPUTER_GUIDE));
            before[0] = secondPlayerProgress();
        });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        boolean[] moved = {false};
        while (!moved[0] && System.nanoTime() < deadline) {
            Thread.sleep(100);
            SwingUtilities.invokeAndWait(() -> moved[0] = secondPlayerProgress() > before[0]);
        }
        assertTrue(moved[0], "컴퓨터가 P2 블록을 내려놓아야 한다.");

        int[] paused = new int[1];
        SwingUtilities.invokeAndWait(() -> {
            press(app.battleScreen(), KeyEvent.VK_ESCAPE);
            paused[0] = secondPlayerProgress();
        });
        Thread.sleep(BattleController.COMPUTER_EASY_MILLIS * 2L);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(paused[0], secondPlayerProgress(), "일시정지 중에는 컴퓨터도 멈춘다.");
            controller.stop();
            assertFalse(controller.isRunning());
        });
    }

    @Test
    @DisplayName("컴퓨터 대전에서 다시 하기를 누르면 다시 컴퓨터와 대전한다")
    void computerRematchKeepsComputer() throws Exception {
        setUp();
        SwingUtilities.invokeAndWait(() -> {
            app.startComputerBattle(BattleMode.ITEM);
            for (int count = 0; count < 50; count++) {
                key(KeyEvent.VK_F, false);
                key(KeyEvent.VK_F, true);
            }
        });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        boolean[] shown = {false};
        while (System.nanoTime() < deadline) {
            SwingUtilities.invokeAndWait(() -> shown[0] = app.battleScreen().isResultVisible());
            if (shown[0]) break;
            Thread.sleep(10);
        }
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(app.battleScreen().isResultVisible());
            button("다시 하기").doClick(0);
            assertTrue(controller.isRunning());
            assertTrue(controller.isAgainstComputer());
            assertTrue(hasLabel("컴퓨터"));

            app.startLocalBattle(BattleMode.NORMAL);
            assertFalse(controller.isAgainstComputer(), "일반 대전으로 시작하면 사람끼리 대전한다.");
            assertNotNull(keyAction(KeyEvent.VK_LEFT));
        });
        controller.stop();
    }

    @Test
    @DisplayName("컴퓨터는 0.5~1초 간격으로 누르고 난이도가 높을수록 빠르다")
    void computerDelayFollowsDifficulty() {
        assertEquals(1_000, BattleController.computerDelayMillis(tetris.game.Difficulty.EASY));
        assertEquals(750, BattleController.computerDelayMillis(tetris.game.Difficulty.NORMAL));
        assertEquals(500, BattleController.computerDelayMillis(tetris.game.Difficulty.HARD));
    }

    /** P2의 진행 정도: 점수와 보드에 고정된 칸 수의 합. 컴퓨터가 블록을 내려놓으면 늘어난다. */
    private int secondPlayerProgress() {
        try {
            var field = BattleController.class.getDeclaredField("p2");
            field.setAccessible(true);
            var session = (tetris.game.PlayerSession) field.get(controller);
            return (int) session.score() + countLocked(session.snapshot().boardCells());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static int countLocked(int[][] cells) {
        int count = 0;
        for (int[] row : cells) for (int cell : row) if (cell != 0) count++;
        return count;
    }
}
