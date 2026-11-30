package tetris.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.image.BufferedImage;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import org.junit.jupiter.api.Test;

class ComboBoxRendererTest {
    @Test void selectedItemHasDrawnCheckEvenWhenAnotherRowIsHighlighted() {
        JComboBox<String> combo = new JComboBox<>(new String[] {"첫 번째", "두 번째", "세 번째"});
        combo.setSelectedIndex(1);
        ComboBoxRenderer renderer = new ComboBoxRenderer(combo);
        JList<String> list = new JList<>(new String[] {"첫 번째", "두 번째", "세 번째"});
        JLabel checked = (JLabel) renderer.getListCellRendererComponent(list, "두 번째", 1, false, false);
        assertEquals("두 번째", checked.getText());
        BufferedImage check = new BufferedImage(14, 14, BufferedImage.TYPE_INT_ARGB);
        checked.setForeground(Color.BLACK);
        var graphics = check.createGraphics();
        try { checked.getIcon().paintIcon(checked, graphics, 0, 0); } finally { graphics.dispose(); }
        assertTrue(hasVisiblePixel(check));

        JLabel highlighted = (JLabel) renderer.getListCellRendererComponent(list, "세 번째", 2, true, true);
        BufferedImage blank = new BufferedImage(14, 14, BufferedImage.TYPE_INT_ARGB);
        graphics = blank.createGraphics();
        try { highlighted.getIcon().paintIcon(highlighted, graphics, 0, 0); } finally { graphics.dispose(); }
        assertFalse(hasVisiblePixel(blank));
        assertNull(((JLabel) renderer.getListCellRendererComponent(list, "두 번째", -1, false, false)).getIcon());
    }

    private static boolean hasVisiblePixel(BufferedImage image) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) != 0) return true;
            }
        }
        return false;
    }
}
