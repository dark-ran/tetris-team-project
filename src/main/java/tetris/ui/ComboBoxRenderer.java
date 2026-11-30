package tetris.ui;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Objects;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JComboBox;
import javax.swing.JList;

/** 선택 표시는 글꼴 문자 대신 직접 그려 모든 플랫폼에서 같은 모양으로 보인다. */
final class ComboBoxRenderer extends DefaultListCellRenderer {
    private final JComboBox<?> combo;
    private static final Icon CHECKED = new CheckIcon(true);
    private static final Icon UNCHECKED = new CheckIcon(false);

    ComboBoxRenderer(JComboBox<?> combo) {
        this.combo = combo;
        setIconTextGap(6);
    }

    @Override
    public Component getListCellRendererComponent(JList<?> list, Object value, int index,
            boolean selected, boolean focused) {
        super.getListCellRendererComponent(list, value, index, selected, focused);
        setIcon(index < 0 ? null : Objects.equals(value, combo.getSelectedItem()) ? CHECKED : UNCHECKED);
        return this;
    }

    private record CheckIcon(boolean checked) implements Icon {
        @Override public int getIconWidth() { return 14; }
        @Override public int getIconHeight() { return 14; }
        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            if (!checked) return;
            Graphics2D copy = (Graphics2D) graphics.create();
            try {
                copy.setColor(component.getForeground());
                copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                copy.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                copy.drawLine(x + 2, y + 7, x + 5, y + 10);
                copy.drawLine(x + 5, y + 10, x + 12, y + 3);
            } finally {
                copy.dispose();
            }
        }
    }
}
