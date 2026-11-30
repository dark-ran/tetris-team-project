package tetris.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import tetris.game.BattleMode;
import tetris.game.MultiBattleRules;

/**
 * 여러 명 P2P 대전의 접속과 대기실 화면. 방장(서버)이 방을 만들고 최대 3명이 같은 주소로 참가한다.
 * 대기실에는 참가자 목록과 준비 상태를 보여주며, 방장만 모드를 고를 수 있다.
 */
public final class MultiLobbyScreen extends JPanel {
    static { AppTheme.install(); }

    private static final String CONNECTION = "connection";
    private static final String ROOM = "room";

    private final CardLayout layout = new CardLayout();
    private final JPanel cards = ScreenSupport.transparentPanel(layout);
    private final JComboBox<String> hostAddress = new JComboBox<>();
    private final JTextField remoteAddress = new JTextField();
    private final BattleModeSelectPanel modes = new BattleModeSelectPanel();
    private final JPanel players = ScreenSupport.transparentPanel(new GridLayout(MultiBattleRules.MAX_PLAYERS, 1, 0, 6));
    private final JLabel role = ScreenSupport.sectionTitle("대기실");
    private final JLabel status = ScreenSupport.mutedLabel("방을 만들거나 방장의 주소로 참가하세요.");
    private final JButton create;
    private final JButton join;
    private final JButton ready;
    private final JButton disconnect;

    public MultiLobbyScreen(Runnable onCreate, Runnable onJoin, Consumer<BattleMode> onMode,
            Runnable onReady, Runnable onDisconnect, Runnable onOneOnOne, Runnable onBack) {
        ScreenSupport.prepareScreen(this, "여러 명 대전",
                "같은 네트워크의 PC 2~4대가 한 방에 모여 대전합니다.");
        create = ScreenSupport.primaryButton("방 만들기", Objects.requireNonNull(onCreate));
        join = ScreenSupport.primaryButton("참가하기", Objects.requireNonNull(onJoin));
        ready = ScreenSupport.primaryButton("게임 시작", Objects.requireNonNull(onReady));
        disconnect = ScreenSupport.button("연결 닫기", Objects.requireNonNull(onDisconnect));
        JButton oneOnOne = ScreenSupport.button("1:1 대전", Objects.requireNonNull(onOneOnOne));
        JButton back = ScreenSupport.button("시작 메뉴 (Esc)", Objects.requireNonNull(onBack));
        SwingKeyBindings.backOnEscape(this, onBack);
        modes.setOnSelect(Objects.requireNonNull(onMode));
        remoteAddress.addActionListener(event -> { if (join.isEnabled()) onJoin.run(); });

        JPanel connections = ScreenSupport.transparentPanel(new GridLayout(1, 2, 16, 0));
        connections.add(card("방장", "내 PC에서 방을 엽니다. 최대 4명까지 들어올 수 있습니다.",
                "내 주소", hostAddress, create));
        connections.add(card("참가자", "방장에게 받은 주소로 참가합니다.", "방장 IP", remoteAddress, join));
        cards.add(connections, CONNECTION);

        JPanel room = ScreenSupport.framedPanel(new BorderLayout(0, 14));
        room.add(role, BorderLayout.NORTH);
        JPanel body = ScreenSupport.transparentPanel(new BorderLayout(18, 0));
        JPanel list = ScreenSupport.transparentPanel(new BorderLayout(0, 8));
        list.add(ScreenSupport.sectionTitle("참가자"), BorderLayout.NORTH);
        list.add(players, BorderLayout.CENTER);
        list.setPreferredSize(new Dimension(240, 200));
        body.add(list, BorderLayout.WEST);
        body.add(modes, BorderLayout.CENTER);
        room.add(body, BorderLayout.CENTER);
        room.add(ScreenSupport.actionRow(ready), BorderLayout.SOUTH);
        cards.add(room, ROOM);

        status.setFont(AppTheme.font(Font.PLAIN, 14f));
        JPanel feedback = ScreenSupport.framedPanel(new BorderLayout());
        feedback.setBorder(AppTheme.frameBorder(12, 20));
        feedback.add(status, BorderLayout.CENTER);

        JPanel stack = ScreenSupport.transparentPanel(new BorderLayout(0, 14));
        stack.add(cards, BorderLayout.CENTER);
        stack.add(feedback, BorderLayout.SOUTH);
        stack.setPreferredSize(new Dimension(760, 380));
        JPanel centered = ScreenSupport.transparentPanel(new GridBagLayout());
        centered.add(stack);
        add(centered, BorderLayout.CENTER);
        add(ScreenSupport.actionRow(disconnect, oneOnOne, back), BorderLayout.SOUTH);

        styleField(remoteAddress);
        hostAddress.setRenderer(new ComboBoxRenderer(hostAddress));
        hostAddress.setFont(AppTheme.font(Font.PLAIN, 14f));
        hostAddress.setPreferredSize(new Dimension(210, 40));
        showConnection(false);
    }

    private static JPanel card(String title, String description, String fieldName,
            javax.swing.JComponent field, JButton action) {
        JPanel card = ScreenSupport.framedPanel(new BorderLayout(0, 16));
        JPanel intro = ScreenSupport.transparentPanel(new BorderLayout(0, 8));
        JLabel heading = ScreenSupport.sectionTitle(title);
        heading.setFont(AppTheme.font(Font.BOLD, 19f));
        intro.add(heading, BorderLayout.NORTH);
        intro.add(ScreenSupport.mutedLabel(description), BorderLayout.CENTER);
        card.add(intro, BorderLayout.NORTH);
        JPanel entry = ScreenSupport.transparentPanel(new BorderLayout(0, 8));
        JLabel label = new JLabel(fieldName);
        label.setLabelFor(field);
        entry.add(label, BorderLayout.NORTH);
        entry.add(field, BorderLayout.CENTER);
        JPanel row = ScreenSupport.transparentPanel(new BorderLayout());
        row.add(entry, BorderLayout.NORTH);
        card.add(row, BorderLayout.CENTER);
        card.add(action, BorderLayout.SOUTH);
        return card;
    }

    private static void styleField(JTextField field) {
        field.setBackground(AppTheme.SURFACE_RAISED);
        field.setForeground(AppTheme.TEXT);
        field.setDisabledTextColor(AppTheme.MUTED);
        field.setCaretColor(AppTheme.YELLOW);
        field.setFont(AppTheme.font(Font.PLAIN, 14f));
        field.setPreferredSize(new Dimension(210, 40));
        field.setBorder(AppTheme.frameBorder(8, 10));
    }

    public void setHostAddresses(List<String> addresses) {
        hostAddress.removeAllItems();
        addresses.forEach(hostAddress::addItem);
    }

    public String hostAddress() {
        return (String) hostAddress.getSelectedItem();
    }

    public void setHostAddress(String address) {
        hostAddress.setSelectedItem(address);
    }

    public String remoteAddress() {
        return remoteAddress.getText();
    }

    public void setRemoteAddress(String address) {
        remoteAddress.setText(address);
    }

    public void showConnection(boolean connecting) {
        create.setEnabled(!connecting);
        join.setEnabled(!connecting);
        hostAddress.setEnabled(!connecting);
        remoteAddress.setEnabled(!connecting);
        disconnect.setVisible(connecting);
        disconnect.setText("접속 취소");
        layout.show(cards, CONNECTION);
    }

    /**
     * 대기실을 보여준다.
     *
     * @param names 참가자 이름. 내 이름에는 "(나)"를 붙여 넘긴다.
     * @param readyFlags 참가자별 준비 여부
     */
    public void showRoom(boolean hosting, List<String> names, boolean[] readyFlags, BattleMode mode,
            boolean canReady, boolean localReady) {
        role.setText(hosting ? "대기실 · 방장" : "대기실 · 참가자");
        players.removeAll();
        for (int index = 0; index < MultiBattleRules.MAX_PLAYERS; index++) {
            JLabel label;
            if (index < names.size()) {
                label = new JLabel((index + 1) + ". " + names.get(index)
                        + (readyFlags[index] ? "  · 준비 완료" : "  · 대기 중"));
                label.setForeground(readyFlags[index] ? AppTheme.YELLOW : AppTheme.TEXT);
            } else {
                label = ScreenSupport.mutedLabel((index + 1) + ". 빈 자리");
            }
            label.setFont(AppTheme.font(Font.PLAIN, 14f));
            label.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
            players.add(label);
        }
        players.revalidate();
        players.repaint();
        modes.setSelectable(hosting);
        modes.setSelected(mode);
        ready.setEnabled(canReady);
        ready.setText(localReady ? "다른 참가자 대기 중" : "게임 시작");
        disconnect.setText(hosting ? "방 닫기" : "방 나가기");
        disconnect.setVisible(true);
        layout.show(cards, ROOM);
    }

    public void showStatus(String message, boolean warning) {
        status.setText(message);
        status.setForeground(warning ? AppTheme.ORANGE : AppTheme.TEXT);
    }

    public String statusText() {
        return status.getText();
    }

    public void focusConnection() {
        SwingKeyBindings.focus(remoteAddress.getText().isBlank() ? create : remoteAddress);
    }

    public void focusReady() {
        SwingKeyBindings.focus(ready);
    }
}
