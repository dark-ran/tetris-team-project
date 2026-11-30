package tetris.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.OverlayLayout;
import javax.swing.SwingConstants;
import tetris.game.AttackQueue;
import tetris.game.PlayerSnapshot;

/**
 * 여러 명 P2P 대전 화면. 플레이어마다 이름·보드·점수·넘어올 줄을 작게 나란히 보여준다.
 * 내 보드는 이름을 노란색으로 표시하고, 탈락한 플레이어는 이름 옆에 "탈락"을 붙인다.
 */
public final class MultiBattleScreen extends JPanel {
    static { AppTheme.install(); }

    private final JPanel boards = ScreenSupport.transparentPanel(new GridLayout(1, 0, 14, 0));
    private final JLabel modeLabel = ScreenSupport.sectionTitle("");
    private final JLabel timerLabel = ScreenSupport.sectionTitle("");
    private final JLabel statusLabel = ScreenSupport.mutedLabel(" ");
    private final JLabel guideLabel = ScreenSupport.mutedLabel(" ");
    private final JPanel result = ScreenSupport.transparentPanel(new GridBagLayout());
    private final JLabel resultTitle = new JLabel("", SwingConstants.CENTER);
    private final JPanel resultLines = ScreenSupport.verticalPanel();
    private final JButton resultButton = ScreenSupport.primaryButton("대기실로", () -> { });
    private final List<Slot> slots = new ArrayList<>();
    private final List<KeyStroke> boundKeys = new ArrayList<>();
    private Runnable onResult = () -> { };

    private record Slot(JLabel name, BattleBoardView board, JLabel info, String baseName) { }

    public MultiBattleScreen() {
        super(new BorderLayout());
        setBackground(AppTheme.BACKGROUND);
        setOpaque(true);
        JPanel header = ScreenSupport.transparentPanel(new BorderLayout(12, 0));
        header.setBorder(javax.swing.BorderFactory.createEmptyBorder(14, 20, 8, 20));
        header.add(modeLabel, BorderLayout.WEST);
        header.add(statusLabel, BorderLayout.CENTER);
        timerLabel.setForeground(AppTheme.YELLOW);
        header.add(timerLabel, BorderLayout.EAST);
        statusLabel.setHorizontalAlignment(SwingConstants.CENTER);

        boards.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 20, 0, 20));
        // 결과 창이 보드 위에 겹쳐 그려지도록 겹침 그리기 최적화를 끈다.
        JPanel layered = new JPanel() {
            @Override public boolean isOptimizedDrawingEnabled() { return false; }
        };
        layered.setOpaque(false);
        layered.setLayout(new OverlayLayout(layered));
        buildResult();
        result.setAlignmentX(0.5f);
        result.setAlignmentY(0.5f);
        boards.setAlignmentX(0.5f);
        boards.setAlignmentY(0.5f);
        layered.add(result);
        layered.add(boards);

        guideLabel.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 20, 14, 20));
        add(header, BorderLayout.NORTH);
        add(layered, BorderLayout.CENTER);
        add(guideLabel, BorderLayout.SOUTH);
        resultButton.addActionListener(event -> onResult.run());
    }

    private void buildResult() {
        result.setVisible(false);
        resultTitle.setFont(AppTheme.font(Font.BOLD, 28f));
        resultTitle.setForeground(AppTheme.YELLOW);
        JPanel box = ScreenSupport.verticalPanel();
        resultTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        resultLines.setAlignmentX(Component.CENTER_ALIGNMENT);
        resultButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(resultTitle);
        box.add(Box.createVerticalStrut(12));
        box.add(resultLines);
        box.add(Box.createVerticalStrut(16));
        box.add(resultButton);
        JPanel frame = ScreenSupport.framedPanel(new BorderLayout());
        frame.add(box);
        frame.setPreferredSize(new Dimension(360, 280));
        result.add(frame);
    }

    /** 참가자를 정한다. me는 내 번호이며 이름에 "(나)"를 붙인다. */
    public void setPlayers(List<String> names, int me) {
        Objects.requireNonNull(names);
        boards.removeAll();
        slots.clear();
        for (int index = 0; index < names.size(); index++) {
            String base = names.get(index) + (index == me ? " (나)" : "");
            JLabel name = new JLabel(base);
            name.setFont(AppTheme.font(Font.BOLD, 15f));
            name.setForeground(index == me ? AppTheme.YELLOW : AppTheme.TEXT);
            BattleBoardView board = new BattleBoardView();
            board.getAccessibleContext().setAccessibleName(base + " 보드");
            JLabel info = ScreenSupport.mutedLabel(infoText(null));
            JPanel column = ScreenSupport.transparentPanel(new BorderLayout(0, 6));
            column.add(name, BorderLayout.NORTH);
            column.add(board, BorderLayout.CENTER);
            column.add(info, BorderLayout.SOUTH);
            boards.add(column);
            slots.add(new Slot(name, board, info, base));
        }
        boards.revalidate();
        boards.repaint();
    }

    public void setMode(String mode) {
        modeLabel.setText(mode);
    }

    public void render(int index, PlayerSnapshot snapshot, boolean out) {
        Slot slot = slots.get(index);
        slot.board().render(snapshot);
        slot.info().setText(infoText(snapshot));
        slot.name().setText(out ? slot.baseName() + " · 탈락" : slot.baseName());
    }

    private static String infoText(PlayerSnapshot snapshot) {
        long score = snapshot == null ? 0 : snapshot.score();
        int attacks = snapshot == null ? 0 : snapshot.pendingAttackLines().size();
        return "점수 " + score + " · 넘어올 줄 " + attacks + "/" + AttackQueue.MAX_LINES;
    }

    public void setRemainingMillis(long millis) {
        long seconds = Math.max(0, (millis + 999) / 1000);
        timerLabel.setText(String.format("%d:%02d", seconds / 60, seconds % 60));
    }

    public void hideTimer() {
        timerLabel.setText("");
    }

    public void setStatus(String message) {
        statusLabel.setText(message == null || message.isEmpty() ? " " : message);
    }

    public void setGuide(String guide) {
        guideLabel.setText(guide == null || guide.isEmpty() ? " " : guide);
    }

    /**
     * 화면이 보이는 동안 키 하나를 연결한다. 결과가 떠 있으면 무시한다.
     * 다른 화면과 같이 Shift·Ctrl 등 보조키를 누른 상태의 입력도 같은 동작으로 받는다.
     * 보조키 자체를 조작 키로 정한 경우에도 그 키를 누르면 동작한다.
     */
    public void bindKey(int keyCode, Runnable onPress) {
        Objects.requireNonNull(onPress);
        String name = "multi-key-" + keyCode;
        getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                if (!result.isVisible()) onPress.run();
            }
        });
        for (KeyStroke stroke : SwingKeyBindings.gameplayStrokes(keyCode, false)) {
            getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(stroke, name);
            boundKeys.add(stroke);
        }
    }

    public void clearKeys() {
        for (KeyStroke stroke : boundKeys) {
            Object name = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(stroke);
            getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).remove(stroke);
            if (name != null) getActionMap().remove(name);
        }
        boundKeys.clear();
    }

    /** 결과와 순위를 보여준다. 버튼을 누르면 onBack이 불린다. */
    public void showResult(String title, List<String> lines, Runnable onBack) {
        resultTitle.setText(title);
        resultLines.removeAll();
        for (String line : lines) {
            JLabel label = new JLabel(line, SwingConstants.CENTER);
            label.setForeground(AppTheme.TEXT);
            label.setFont(AppTheme.font(Font.PLAIN, 15f));
            label.setAlignmentX(Component.CENTER_ALIGNMENT);
            resultLines.add(label);
        }
        onResult = Objects.requireNonNull(onBack);
        result.setVisible(true);
        revalidate();
        repaint();
        SwingKeyBindings.focus(resultButton);
    }

    public void hideResult() {
        result.setVisible(false);
        repaint();
    }

    public boolean isResultVisible() {
        return result.isVisible();
    }

    public void focusBoards() {
        if (!slots.isEmpty()) SwingKeyBindings.focus(slots.getFirst().board());
        else SwingKeyBindings.focus(this);
    }

    public int playerCount() {
        return slots.size();
    }

    public String playerName(int index) {
        return slots.get(index).name().getText();
    }

    public String statusText() {
        return statusLabel.getText();
    }

    public PlayerSnapshot snapshot(int index) {
        return slots.get(index).board().snapshot();
    }
}
