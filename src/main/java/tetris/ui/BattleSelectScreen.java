package tetris.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.JCheckBox;
import javax.swing.JPanel;
import tetris.game.BattleMode;

/**
 * 시작 메뉴의 "대전 모드"에서 여는 한 PC 대전 모드 선택 화면. 고른 모드는 콜백으로 전달한다.
 * "컴퓨터와 대전"을 켜고 모드를 고르면 P2를 컴퓨터가 조작하는 대전을 시작한다.
 */
public class BattleSelectScreen extends JPanel {
    static { AppTheme.install(); }

    private final BattleModeSelectPanel modes = new BattleModeSelectPanel();
    private final JCheckBox computer = new JCheckBox("컴퓨터와 대전 (P2를 컴퓨터가 조작)");

    public BattleSelectScreen(Consumer<BattleMode> onSelect, Runnable onBack) {
        this(onSelect, null, onBack);
    }

    /** onComputerSelect가 null이면 컴퓨터 대전 선택지를 보여주지 않는다. */
    public BattleSelectScreen(Consumer<BattleMode> onSelect, Consumer<BattleMode> onComputerSelect, Runnable onBack) {
        Objects.requireNonNull(onSelect);
        Objects.requireNonNull(onBack);
        ScreenSupport.prepareScreen(this, "한 PC 대전", "한 PC에서 2명이 대결합니다. 모드를 고르면 바로 시작합니다.");
        modes.setOnSelect(mode -> {
            if (onComputerSelect != null && computer.isSelected()) onComputerSelect.accept(mode);
            else onSelect.accept(mode);
        });
        JPanel frame = ScreenSupport.framedPanel(new BorderLayout(0, 10));
        frame.add(modes, BorderLayout.CENTER);
        computer.setOpaque(false);
        computer.setFont(AppTheme.font(java.awt.Font.PLAIN, 14f));
        computer.setForeground(AppTheme.TEXT);
        computer.setVisible(onComputerSelect != null);
        frame.add(computer, BorderLayout.SOUTH);
        frame.setPreferredSize(new Dimension(460, onComputerSelect != null ? 280 : 240));
        JPanel center = ScreenSupport.transparentPanel(new GridBagLayout());
        center.add(frame);
        add(center, BorderLayout.CENTER);
        add(ScreenSupport.actionRow(ScreenSupport.button("뒤로 (Esc)", onBack)), BorderLayout.SOUTH);
        SwingKeyBindings.backOnEscape(this, onBack);
    }

    public void showScreen() {
        modes.setSelected(null);
        modes.focusFirst();
    }

    JCheckBox computerOption() {
        return computer;
    }

    BattleModeSelectPanel modes() {
        return modes;
    }
}
