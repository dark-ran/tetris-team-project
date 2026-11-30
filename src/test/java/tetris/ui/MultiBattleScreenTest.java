package tetris.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("여러 명 대전 화면")
class MultiBattleScreenTest {
    private static boolean fire(MultiBattleScreen screen, int code, int modifiers) {
        Object name = screen.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(code, modifiers, false));
        if (name == null) return false;
        screen.getActionMap().get(name).actionPerformed(new ActionEvent(screen, ActionEvent.ACTION_PERFORMED, ""));
        return true;
    }

    @Test
    @DisplayName("보조키를 누른 상태의 입력과 보조키 자체를 조작 키로 쓴 입력을 모두 받고, 해제하면 모두 지운다")
    void modifierKeysWorkLikeOtherScreens() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            MultiBattleScreen screen = new MultiBattleScreen();
            screen.setPlayers(List.of("방장", "참가자 1"), 0);
            AtomicInteger left = new AtomicInteger();
            AtomicInteger drop = new AtomicInteger();
            screen.bindKey(KeyEvent.VK_LEFT, left::incrementAndGet);
            screen.bindKey(KeyEvent.VK_SHIFT, drop::incrementAndGet);

            assertTrue(fire(screen, KeyEvent.VK_LEFT, 0));
            assertTrue(fire(screen, KeyEvent.VK_LEFT, InputEvent.CTRL_DOWN_MASK), "다른 사람이 Ctrl을 누르고 있어도 동작한다.");
            assertTrue(fire(screen, KeyEvent.VK_SHIFT, InputEvent.SHIFT_DOWN_MASK), "Shift를 조작 키로 쓴 경우");
            assertEquals(2, left.get());
            assertEquals(1, drop.get());

            screen.showResult("승리!", List.of("1위  방장"), () -> { });
            assertTrue(screen.isResultVisible());
            fire(screen, KeyEvent.VK_LEFT, 0);
            assertEquals(2, left.get(), "결과가 떠 있으면 조작 키를 무시한다.");
            screen.hideResult();

            screen.clearKeys();
            for (KeyStroke stroke : SwingKeyBindings.gameplayStrokes(KeyEvent.VK_LEFT, false)) {
                assertNull(screen.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(stroke));
            }
            assertEquals(2, screen.playerCount());
            assertEquals("방장 (나)", screen.playerName(0));
        });
    }
}
