package tetris.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tetris.input.InputHandler;
import tetris.settings.GameSettings;

class GameplayModifierKeyTest {
    @ParameterizedTest
    @MethodSource("modifiers")
    void savedModifierKeyRespondsToItsRealAwtStroke(int code, int mask) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            AtomicInteger received = new AtomicInteger();
            GameScreen screen = new GameScreen(() -> {}, () -> {}, () -> {});
            screen.applySettings(GameSettings.defaultSettings().withKeyBindings(Map.of("LEFT", code)));
            screen.setInputHandler(new InputHandler() {
                @Override public void handleKey(int key) { assertEquals(code, key); received.incrementAndGet(); }
            });
            invoke(screen, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, code, mask, false);
            assertEquals(1, received.get());
            screen.applySettings(GameSettings.defaultSettings());
            assertNull(screen.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                    .get(stroke(screen, code, mask, false)), "변경 전 보조키는 모두 해제해야 한다.");
        });
    }

    @ParameterizedTest
    @MethodSource("modifiers")
    void battlePressAndReleaseWorkEvenWhenAnotherModifierIsHeld(int code, int mask) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            BattleScreen screen = new BattleScreen();
            AtomicInteger pressed = new AtomicInteger();
            AtomicInteger released = new AtomicInteger();
            screen.bindKey(code, pressed::incrementAndGet, released::incrementAndGet);
            invoke(screen, JComponent.WHEN_IN_FOCUSED_WINDOW, code, mask | InputEvent.SHIFT_DOWN_MASK, false);
            invoke(screen, JComponent.WHEN_IN_FOCUSED_WINDOW, code, 0, true);
            assertEquals(1, pressed.get());
            assertEquals(1, released.get());
            screen.clearKeys();
            assertNull(screen.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                    .get(stroke(screen, code, mask, false)));
        });
    }

    @Test
    void otherPlayerKeysAndEscapeStillWorkWithModifiersHeldAndMenuBlocksGameplay() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            BattleScreen screen = new BattleScreen();
            AtomicInteger moves = new AtomicInteger();
            screen.bindKey(KeyEvent.VK_RIGHT, moves::incrementAndGet, null);
            screen.bindKey(KeyEvent.VK_ESCAPE, screen::showMenu, null);
            screen.setMenuActions(screen::hideMenu, () -> {}, () -> {}, () -> {});
            int held = InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK;
            invoke(screen, JComponent.WHEN_IN_FOCUSED_WINDOW, KeyEvent.VK_RIGHT, held, false);
            assertEquals(1, moves.get());
            invoke(screen, JComponent.WHEN_IN_FOCUSED_WINDOW, KeyEvent.VK_ESCAPE, held, false);
            assertTrue(screen.isMenuVisible());
            invoke(screen, JComponent.WHEN_IN_FOCUSED_WINDOW, KeyEvent.VK_RIGHT, held, false);
            assertEquals(1, moves.get());
            invoke(screen, JComponent.WHEN_IN_FOCUSED_WINDOW, KeyEvent.VK_ESCAPE, held, false);
            assertFalse(screen.isMenuVisible());
        });
    }

    static Stream<Arguments> modifiers() {
        return Stream.of(Arguments.of(KeyEvent.VK_SHIFT, InputEvent.SHIFT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_CONTROL, InputEvent.CTRL_DOWN_MASK),
                Arguments.of(KeyEvent.VK_ALT, InputEvent.ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_META, InputEvent.META_DOWN_MASK),
                Arguments.of(KeyEvent.VK_ALT_GRAPH, InputEvent.ALT_GRAPH_DOWN_MASK));
    }

    static KeyStroke stroke(JComponent screen, int code, int mask, boolean released) {
        return KeyStroke.getKeyStrokeForEvent(new KeyEvent(screen,
                released ? KeyEvent.KEY_RELEASED : KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), mask, code, KeyEvent.CHAR_UNDEFINED));
    }

    static void invoke(JComponent screen, int condition, int code, int mask, boolean released) {
        Object name = screen.getInputMap(condition).get(stroke(screen, code, mask, released));
        assertNotNull(name, "실제 AWT 키 입력에 대응하는 동작이 있어야 한다.");
        screen.getActionMap().get(name).actionPerformed(new ActionEvent(screen, 0, "modifier"));
    }
}
