package tetris.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import tetris.settings.GameSettings;

class SettingsKeyCaptureTest {
    private enum Target { SINGLE, PLAYER1, PLAYER2 }

    @ParameterizedTest @EnumSource(Target.class)
    void leavingAKeyButtonCancelsCaptureUntilItIsSelectedAgain(Target target) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SettingsScreen screen = new SettingsScreen(() -> {});
            JButton button = leftButton(screen, target);
            int original = bindings(screen.values(), target).get("LEFT");
            button.doClick(0);
            for (var listener : button.getFocusListeners()) {
                listener.focusLost(new FocusEvent(button, FocusEvent.FOCUS_LOST));
            }
            assertFalse(press(button, KeyEvent.VK_SHIFT).isConsumed());
            assertEquals(original, bindings(screen.values(), target).get("LEFT"));

            button.doClick(0);
            assertTrue(press(button, KeyEvent.VK_SHIFT).isConsumed());
            assertOnlyLeftChanged(screen.values(), target);
        });
    }

    @ParameterizedTest @MethodSource("invalidKeys")
    void reservedAndUndefinedKeysKeepTheBindingAndEndCapture(Target target, int code) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SettingsScreen screen = new SettingsScreen(() -> {});
            JButton button = leftButton(screen, target);
            String original = button.getText();
            SettingsScreen.Values before = screen.values();
            button.doClick(0);
            assertTrue(press(button, code).isConsumed());
            assertEquals(before, screen.values());
            assertEquals(original, button.getText());
            assertFalse(press(button, KeyEvent.VK_SHIFT).isConsumed());
            assertEquals(before, screen.values());
        });
    }

    private static Stream<Arguments> invalidKeys() {
        return Stream.of(Target.values()).flatMap(target -> Stream.of(
                Arguments.of(target, KeyEvent.VK_ESCAPE), Arguments.of(target, KeyEvent.VK_UNDEFINED)));
    }

    private static void assertOnlyLeftChanged(SettingsScreen.Values values, Target changed) {
        for (Target target : Target.values()) {
            Map<String, Integer> defaults = switch (target) {
                case SINGLE -> GameSettings.DEFAULT_KEY_BINDINGS;
                case PLAYER1 -> GameSettings.DEFAULT_P1_KEY_BINDINGS;
                case PLAYER2 -> GameSettings.DEFAULT_P2_KEY_BINDINGS;
            };
            defaults.forEach((action, code) -> assertEquals(target == changed && action.equals("LEFT")
                    ? KeyEvent.VK_SHIFT : code, bindings(values, target).get(action)));
        }
    }

    private static Map<String, Integer> bindings(SettingsScreen.Values values, Target target) {
        return switch (target) {
            case SINGLE -> values.keys();
            case PLAYER1 -> values.p1Keys();
            case PLAYER2 -> values.p2Keys();
        };
    }

    private static JButton leftButton(SettingsScreen screen, Target target) {
        String text = target == Target.PLAYER1 ? "A" : "←";
        List<JButton> buttons = tree(screen).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> text.equals(button.getText())).toList();
        return buttons.get(target == Target.PLAYER2 ? 1 : 0);
    }

    private static KeyEvent press(JButton button, int code) {
        KeyEvent event = new KeyEvent(button, KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                code == KeyEvent.VK_SHIFT ? InputEvent.SHIFT_DOWN_MASK : 0, code, KeyEvent.CHAR_UNDEFINED);
        for (var listener : button.getKeyListeners()) listener.keyPressed(event);
        return event;
    }

    private static Stream<Component> tree(Component root) {
        return root instanceof Container parent ? Stream.concat(Stream.of(root),
                Stream.of(parent.getComponents()).flatMap(SettingsKeyCaptureTest::tree)) : Stream.of(root);
    }
}
