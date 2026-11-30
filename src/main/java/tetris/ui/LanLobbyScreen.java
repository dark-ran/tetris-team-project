package tetris.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.plaf.basic.BasicComboBoxUI;
import tetris.game.BattleMode;

/** P2P 접속과 대기실을 기존 대전 메뉴와 같은 구성으로 표시한다. */
public final class LanLobbyScreen extends JPanel {
    private static final String CONNECTION = "connection";
    private static final String ROOM = "room";

    private final CardLayout layout = new CardLayout();
    private final JPanel cards = ScreenSupport.transparentPanel(layout);
    private final JPanel stack = ScreenSupport.transparentPanel(new BorderLayout(0, 14));
    private final JComboBox<String> hostAddress = new JComboBox<>();
    private final JTextField remoteAddress = new JTextField();
    private final BattleModeSelectPanel modes = new BattleModeSelectPanel();
    private final JLabel status = ScreenSupport.mutedLabel("연결 방식을 선택하세요.");
    private final JLabel role = ScreenSupport.sectionTitle("대기실");
    private final JButton host;
    private final JButton join;
    private final JButton ready;
    private final JButton disconnect;
    private final JButton multi;
    private Runnable onMulti;
    private final JTextArea chatLog = new JTextArea();
    private final JTextField chatInput = new JTextField();
    private final JButton chatSend;
    private Consumer<String> onChat = message -> { };

    /** 채팅 한 번에 보낼 수 있는 최대 글자 수. */
    public static final int MAX_CHAT_LENGTH = 100;

    public LanLobbyScreen(Runnable onHost, Runnable onJoin, Consumer<BattleMode> onMode,
            Runnable onReady, Runnable onDisconnect, Runnable onBack) {
        ScreenSupport.prepareScreen(this, "P2P 대전",
                "같은 네트워크에 연결된 두 PC에서 대전합니다.");
        host = ScreenSupport.primaryButton("서버 열기", onHost);
        join = ScreenSupport.primaryButton("클라이언트 접속", onJoin);
        ready = ScreenSupport.primaryButton("게임 시작", onReady);
        disconnect = ScreenSupport.button("연결 닫기", onDisconnect);
        chatSend = ScreenSupport.button("보내기", this::sendChat);
        JButton back = ScreenSupport.button("시작 메뉴 (Esc)", onBack);
        multi = ScreenSupport.button("여러 명 대전", () -> { if (onMulti != null) onMulti.run(); });
        multi.setVisible(false);
        SwingKeyBindings.backOnEscape(this, onBack);
        remoteAddress.addActionListener(event -> { if (join.isEnabled()) onJoin.run(); });
        modes.setOnSelect(onMode);

        JPanel connections = ScreenSupport.transparentPanel(new GridLayout(1, 2, 16, 0));
        connections.add(connectionCard("서버", "내 PC에서 방을 엽니다.", "서버 주소", hostAddress, host));
        connections.add(connectionCard("클라이언트", "방장에게 받은 주소로 접속합니다.", "상대 IP", remoteAddress, join));
        cards.add(connections, CONNECTION);

        JPanel room = ScreenSupport.framedPanel(new BorderLayout(0, 18));
        room.add(role, BorderLayout.NORTH);
        JPanel body = ScreenSupport.transparentPanel(new BorderLayout(18, 0));
        body.add(modes, BorderLayout.CENTER);
        body.add(chatPanel(), BorderLayout.EAST);
        room.add(body, BorderLayout.CENTER);
        room.add(ScreenSupport.actionRow(ready), BorderLayout.SOUTH);
        cards.add(room, ROOM);

        status.setFont(AppTheme.font(Font.PLAIN, 14f));
        JPanel feedback = ScreenSupport.framedPanel(new BorderLayout());
        feedback.setBorder(AppTheme.frameBorder(12, 20));
        feedback.add(status, BorderLayout.CENTER);

        stack.add(cards, BorderLayout.CENTER);
        stack.add(feedback, BorderLayout.SOUTH);
        JPanel centered = ScreenSupport.transparentPanel(new GridBagLayout());
        centered.add(stack);
        add(centered, BorderLayout.CENTER);
        add(ScreenSupport.actionRow(disconnect, multi, back), BorderLayout.SOUTH);

        styleAddressFields();
        styleChat();
        showConnection(false);
    }

    /** 대기실 채팅: 주고받은 메시지 기록, 입력칸, 보내기 버튼. */
    private JPanel chatPanel() {
        JPanel chat = ScreenSupport.transparentPanel(new BorderLayout(0, 8));
        chat.add(ScreenSupport.sectionTitle("채팅"), BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(chatLog);
        scroll.setBorder(BorderFactory.createLineBorder(AppTheme.BORDER));
        scroll.getViewport().setBackground(AppTheme.SURFACE_RAISED);
        chat.add(scroll, BorderLayout.CENTER);
        JPanel input = ScreenSupport.transparentPanel(new BorderLayout(8, 0));
        input.add(chatInput, BorderLayout.CENTER);
        input.add(chatSend, BorderLayout.EAST);
        chat.add(input, BorderLayout.SOUTH);
        chat.setPreferredSize(new Dimension(280, 220));
        return chat;
    }

    private void styleChat() {
        chatLog.setEditable(false);
        chatLog.setLineWrap(true);
        chatLog.setWrapStyleWord(true);
        chatLog.setBackground(AppTheme.SURFACE_RAISED);
        chatLog.setForeground(AppTheme.TEXT);
        chatLog.setFont(AppTheme.font(Font.PLAIN, 13f));
        chatLog.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        chatInput.setBackground(AppTheme.SURFACE_RAISED);
        chatInput.setForeground(AppTheme.TEXT);
        chatInput.setCaretColor(AppTheme.YELLOW);
        chatInput.setFont(AppTheme.font(Font.PLAIN, 13f));
        chatInput.setBorder(AppTheme.frameBorder(6, 8));
        chatInput.addActionListener(event -> sendChat());
    }

    /** 입력칸의 글을 보낸다. 빈 글은 보내지 않고, 너무 길면 앞부분만 보낸다. */
    private void sendChat() {
        String message = chatInput.getText().strip();
        if (message.isEmpty()) return;
        if (message.length() > MAX_CHAT_LENGTH) message = message.substring(0, MAX_CHAT_LENGTH);
        chatInput.setText("");
        onChat.accept(message);
    }

    /** 첫 화면에 "여러 명 대전" 버튼을 보이고, 누르면 onMulti를 부른다. */
    public void setOnMulti(Runnable onMulti) {
        this.onMulti = java.util.Objects.requireNonNull(onMulti);
        multi.setVisible(host.isEnabled() && layoutShowsConnection());
    }

    private boolean layoutShowsConnection() {
        return !disconnect.isVisible();
    }

    /** 채팅을 보낼 때 호출된다. 받은 글은 이미 앞뒤 공백을 지우고 길이를 줄인 상태이다. */
    public void setOnChat(Consumer<String> onChat) {
        this.onChat = java.util.Objects.requireNonNull(onChat);
    }

    /** 채팅 기록에 한 줄을 덧붙이고 마지막 줄이 보이도록 내린다. */
    public void addChatMessage(String speaker, String message) {
        if (!chatLog.getText().isEmpty()) chatLog.append("\n");
        chatLog.append(speaker + ": " + message);
        chatLog.setCaretPosition(chatLog.getDocument().getLength());
    }

    public void clearChat() {
        chatLog.setText("");
        chatInput.setText("");
    }

    public String chatText() {
        return chatLog.getText();
    }

    private static JPanel connectionCard(String title, String description, String fieldName,
            JComponent field, JButton action) {
        JPanel card = ScreenSupport.framedPanel(new BorderLayout(0, 20));
        JPanel introduction = ScreenSupport.transparentPanel(new BorderLayout(0, 8));
        JLabel heading = ScreenSupport.sectionTitle(title);
        heading.setFont(AppTheme.font(Font.BOLD, 19f));
        introduction.add(heading, BorderLayout.NORTH);
        introduction.add(ScreenSupport.mutedLabel(description), BorderLayout.CENTER);
        card.add(introduction, BorderLayout.NORTH);
        JPanel entry = ScreenSupport.transparentPanel(new BorderLayout(0, 8));
        JLabel label = new JLabel(fieldName);
        label.setLabelFor(field);
        entry.add(label, BorderLayout.NORTH);
        entry.add(field, BorderLayout.CENTER);
        JPanel fieldRow = ScreenSupport.transparentPanel(new BorderLayout());
        fieldRow.add(entry, BorderLayout.NORTH);
        card.add(fieldRow, BorderLayout.CENTER);
        card.add(action, BorderLayout.SOUTH);
        return card;
    }

    private void styleAddressFields() {
        hostAddress.setUI(new BasicComboBoxUI() {
            @Override
            public void paintCurrentValueBackground(Graphics graphics, Rectangle bounds, boolean focused) {
                graphics.setColor(AppTheme.SURFACE_RAISED);
                graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override
            public void paintCurrentValue(Graphics graphics, Rectangle bounds, boolean focused) {
                Component value = comboBox.getRenderer().getListCellRendererComponent(
                        listBox, hostAddress.getSelectedItem(), -1, false, false);
                currentValuePane.paintComponent(graphics, value, hostAddress, bounds.x, bounds.y,
                        bounds.width, bounds.height, false);
            }

            @Override
            protected JButton createArrowButton() {
                JButton arrow = new JButton("▼");
                arrow.setFont(AppTheme.font(Font.PLAIN, 17f));
                arrow.setForeground(AppTheme.TEXT);
                arrow.setContentAreaFilled(false);
                arrow.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 1, 0, 0, AppTheme.BORDER),
                        BorderFactory.createEmptyBorder(0, 9, 0, 9)));
                return arrow;
            }
        });
        hostAddress.setBackground(AppTheme.SURFACE_RAISED);
        hostAddress.setForeground(AppTheme.TEXT);
        hostAddress.setFont(AppTheme.font(Font.PLAIN, 14f));
        hostAddress.setPreferredSize(new Dimension(210, 40));
        hostAddress.setBorder(BorderFactory.createLineBorder(AppTheme.BORDER));
        hostAddress.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 8));
                setBackground(selected ? AppTheme.YELLOW : AppTheme.SURFACE_RAISED);
                setForeground(selected ? AppTheme.BACKGROUND
                        : hostAddress.isEnabled() ? AppTheme.TEXT : AppTheme.MUTED);
                return this;
            }
        });
        remoteAddress.setBackground(AppTheme.SURFACE_RAISED);
        remoteAddress.setForeground(AppTheme.TEXT);
        remoteAddress.setDisabledTextColor(AppTheme.MUTED);
        remoteAddress.setCaretColor(AppTheme.YELLOW);
        remoteAddress.setSelectionColor(AppTheme.YELLOW);
        remoteAddress.setSelectedTextColor(AppTheme.BACKGROUND);
        remoteAddress.setFont(AppTheme.font(Font.PLAIN, 14f));
        remoteAddress.setPreferredSize(new Dimension(210, 40));
        remoteAddress.setBorder(AppTheme.frameBorder(8, 10));
    }

    public void setHostAddresses(List<String> addresses) {
        addresses.forEach(hostAddress::addItem);
    }

    public String hostAddress() {
        return (String) hostAddress.getSelectedItem();
    }

    public String remoteAddress() {
        return remoteAddress.getText();
    }

    public void setRemoteAddress(String address) {
        remoteAddress.setText(address);
    }

    public void setMode(BattleMode mode) {
        modes.setSelected(mode);
    }

    public void showConnection(boolean connecting) {
        host.setEnabled(!connecting);
        join.setEnabled(!connecting);
        hostAddress.setEnabled(!connecting);
        remoteAddress.setEnabled(!connecting);
        disconnect.setVisible(connecting);
        disconnect.setText("접속 취소");
        multi.setVisible(!connecting && onMulti != null);
        showCard(CONNECTION, 700, 296);
    }

    public void showRoom(boolean hosting, boolean canSelect, boolean canReady, boolean localReady) {
        role.setText(hosting ? "대기실 · 서버" : "대기실 · 클라이언트");
        modes.setSelectable(canSelect);
        ready.setEnabled(canReady);
        ready.setText(localReady ? "상대 대기 중" : "게임 시작");
        disconnect.setText("연결 닫기");
        disconnect.setVisible(true);
        multi.setVisible(false);
        showCard(ROOM, 820, 352);
    }

    private void showCard(String card, int width, int height) {
        stack.setPreferredSize(new Dimension(width, height));
        layout.show(cards, card);
    }

    public void showStatus(String message, boolean warning) {
        status.setText(message);
        status.setForeground(warning ? AppTheme.ORANGE : AppTheme.TEXT);
    }

    public void focusConnection() {
        SwingKeyBindings.focus(remoteAddress.getText().isBlank() ? host : remoteAddress);
    }

    public void focusRoom(boolean hosting) {
        if (hosting) modes.focusFirst();
        else SwingKeyBindings.focus(ready);
    }

    public void focusDisconnect() {
        SwingKeyBindings.focus(disconnect);
    }
}
