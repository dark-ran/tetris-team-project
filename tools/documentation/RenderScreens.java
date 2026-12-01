import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import tetris.app.AppController;
import tetris.game.BattleMode;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.GameEngine;
import tetris.game.GameMode;
import tetris.game.PlayerSession;
import tetris.scoreboard.ScoreBoardService;
import tetris.scoreboard.ScoreEntry;
import tetris.scoreboard.ScoreRepository;
import tetris.settings.SettingsRepository;
import tetris.settings.SettingsService;
import tetris.ui.BattleScreen;
import tetris.ui.GameOverScreen;
import tetris.ui.LanLobbyScreen;
import tetris.ui.ScoreboardScreen;

/** Render reproducible examples using the application's own Swing components. */
public final class RenderScreens {
    private static final Path OUTPUT = Path.of("docs", "images");

    public static void main(String[] args) throws Exception {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        Path temp = Files.createTempDirectory("tetris-doc-render-");
        SwingUtilities.invokeAndWait(() -> {
            try {
                SettingsService settings = new SettingsService(new SettingsRepository(temp.resolve("settings")));
                AppController app = new AppController(() -> {}, new GameEngine(new Random(7)), null, null,
                        null, new ScoreBoardService(new ScoreRepository(temp.resolve("scores"))), settings, null);
                app.start();
                save(app.view(), "start-menu.png");
                app.startGame(GameMode.ITEM);
                actions(app, GameAction.LEFT, GameAction.LEFT, GameAction.LEFT, GameAction.HARD_DROP,
                        GameAction.RIGHT, GameAction.RIGHT, GameAction.HARD_DROP, GameAction.LEFT,
                        GameAction.ROTATE_CLOCKWISE, GameAction.HARD_DROP, GameAction.RIGHT);
                save(app.view(), "item-mode.png");
                app.showGameMenu();
                save(app.view(), "pause-menu.png");
                app.showSettings();
                save(app.view(), "settings.png");
                app.showStartMenu();
                LanLobbyScreen lobby = new LanLobbyScreen(() -> {}, () -> {}, mode -> {}, () -> {}, () -> {}, () -> {});
                lobby.setHostAddresses(List.of("192.0.2.10"));
                save(lobby, "p2p-lobby.png");
                PlayerSession first = player(17, true);
                PlayerSession second = player(42, false);
                BattleScreen battle = new BattleScreen();
                battle.setMode(BattleMode.NORMAL);
                battle.setControlsGuide("A/D 이동 · S 아래 · W 회전 · F 바로 내리기",
                        "←/→ 이동 · ↓ 아래 · ↑ 회전 · Enter 바로 내리기");
                battle.render(first.snapshot(), second.snapshot());
                save(battle, "battle-mode.png");
                ScoreboardScreen scoreboard = new ScoreboardScreen(() -> {});
                scoreboard.setOnResetScores(() -> {});
                scoreboard.showScreen(List.of(new ScoreEntry("PLAYER", 1240, GameMode.NORMAL, Difficulty.NORMAL),
                        new ScoreEntry("DEMO", 860, GameMode.NORMAL, Difficulty.EASY)));
                save(scoreboard, "scoreboard.png");
                GameOverScreen gameOver = new GameOverScreen(() -> {}, () -> {}, () -> {}, () -> {});
                gameOver.showScreen(2540, true);
                save(gameOver, "game-over.png");
                app.exit();
            } catch (Exception e) { throw new RuntimeException(e); }
        });
    }

    private static PlayerSession player(int seed, boolean first) {
        PlayerSession player = new PlayerSession(new GameEngine(new Random(seed)));
        player.start(BattleMode.NORMAL, Difficulty.NORMAL);
        GameAction side = first ? GameAction.LEFT : GameAction.RIGHT;
        for (int piece = 0; piece < 4; piece++) {
            player.apply(side); player.apply(side); player.apply(GameAction.HARD_DROP);
        }
        return player;
    }

    private static void actions(AppController app, GameAction... actions) {
        for (GameAction action : actions) app.handleAction(action);
    }

    private static void layout(Component component) {
        if (component instanceof Container container) {
            container.doLayout();
            for (Component child : container.getComponents()) layout(child);
        }
    }

    private static void save(JComponent component, String name) throws Exception {
        component.setSize(1040, 860);
        layout(component);
        BufferedImage image = new BufferedImage(2080, 1720, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try { graphics.scale(2, 2); component.printAll(graphics); } finally { graphics.dispose(); }
        ImageIO.write(image, "png", OUTPUT.resolve(name).toFile());
    }
}
