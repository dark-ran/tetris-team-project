package tetris.lan;

import java.awt.CardLayout;
import java.util.Objects;
import javax.swing.JPanel;
import tetris.app.AppController;

/**
 * 시작 메뉴 "P2P 대전" 자리에 들어가는 화면 묶음. 처음에는 1:1 대전 화면을 보여주고,
 * "여러 명 대전"을 누르면 여러 명 대전 화면으로 바꾼다.
 */
public final class LanHub extends JPanel implements AutoCloseable {
    private static final String ONE_ON_ONE = "one-on-one";
    private static final String MULTI = "multi";

    private final CardLayout cards = new CardLayout();
    private final LanLobby lobby;
    private final MultiLobby multi;
    private boolean showingMulti;

    public LanHub(AppController app) {
        this(new LanLobby(Objects.requireNonNull(app)), app);
    }

    LanHub(LanLobby lobby, AppController app) {
        this.lobby = Objects.requireNonNull(lobby);
        this.multi = new MultiLobby(app, this::showOneOnOne);
        setLayout(cards);
        setOpaque(false);
        add(lobby, ONE_ON_ONE);
        add(multi, MULTI);
        lobby.setOnMulti(this::showMulti);
        cards.show(this, ONE_ON_ONE);
    }

    /** P2P 대전 화면에 들어올 때 부른다. 여러 명 방에 연결돼 있으면 그 화면을, 아니면 1:1 첫 화면을 보여준다. */
    public void show() {
        if (showingMulti && !multi.isIdle()) {
            multi.showLobby();
            return;
        }
        showOneOnOne();
    }

    private void showOneOnOne() {
        showingMulti = false;
        cards.show(this, ONE_ON_ONE);
        lobby.showLobby();
    }

    private void showMulti() {
        if (!lobby.isIdle()) return;
        showingMulti = true;
        cards.show(this, MULTI);
        multi.showLobby();
    }

    LanLobby lobby() {
        return lobby;
    }

    MultiLobby multi() {
        return multi;
    }

    @Override public void close() {
        lobby.close();
        multi.close();
    }
}
