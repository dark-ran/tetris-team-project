package tetris.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tetris.board.Board;
import tetris.game.BattleMode;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.PlayerSession;

@DisplayName("컴퓨터 대전 상대")
class ComputerPlayerTest {
    private static final Set<GameAction> KEYS = EnumSet.of(GameAction.LEFT, GameAction.RIGHT,
            GameAction.ROTATE_CLOCKWISE, GameAction.HARD_DROP);

    /** 컴퓨터만으로 게임을 진행한다. 세 번 누를 때마다 한 칸씩 자동 낙하한다. */
    private static PlayerSession playAlone(BattleMode mode, int pieces) {
        PlayerSession session = new PlayerSession();
        session.start(mode, Difficulty.NORMAL);
        ComputerPlayer computer = new ComputerPlayer();
        int dropped = 0;
        for (int step = 0; step < pieces * 40 && dropped < pieces && !session.isGameOver(); step++) {
            GameAction action = computer.nextAction(session.snapshot());
            assertNotNull(action);
            assertTrue(KEYS.contains(action), "컴퓨터는 사람이 누를 수 있는 키만 고른다: " + action);
            session.apply(action);
            if (action == GameAction.HARD_DROP) dropped++;
            if (step % 3 == 2) session.apply(GameAction.TICK);
        }
        return session;
    }

    @Test
    @DisplayName("혼자 블록 100개를 놓는 동안 쌓여 죽지 않고 줄을 꾸준히 지운다")
    void clearsLinesAndSurvives() {
        PlayerSession session = playAlone(BattleMode.NORMAL, 100);
        assertTrue(!session.isGameOver(), "블록 100개 안에 쌓여 끝나면 안 된다.");
        assertTrue(session.snapshot().totalClearedRows() >= 20,
                "지운 줄: " + session.snapshot().totalClearedRows());
    }

    @Test
    @DisplayName("아이템 대전에서도 무게추·폭탄을 포함해 계속 진행할 수 있다")
    void playsItemMode() {
        PlayerSession session = playAlone(BattleMode.ITEM, 120);
        assertTrue(session.snapshot().totalClearedRows() >= 20,
                "지운 줄: " + session.snapshot().totalClearedRows());
    }

    @Test
    @DisplayName("오른쪽 끝 한 줄 구멍에는 세운 I 블록을 넣는다")
    void fillsWellWithVerticalI() {
        int[][] board = new int[Board.ROWS][Board.COLUMNS];
        for (int row = Board.ROWS - 4; row < Board.ROWS; row++) {
            for (int column = 0; column < Board.COLUMNS - 1; column++) board[row][column] = 1;
        }
        int[][] horizontalI = {{0, 0}, {0, 1}, {0, 2}, {0, 3}};
        ComputerPlayer.Placement placement = ComputerPlayer.bestPlacement(board, horizontalI, true, 0);
        assertEquals(Board.COLUMNS - 1, placement.left());
        assertEquals("0,0;1,0;2,0;3,0;", placement.shapeKey());

        ComputerPlayer.Placement fixed = ComputerPlayer.bestPlacement(board, horizontalI, false, 0);
        assertEquals("0,0;0,1;0,2;0,3;", fixed.shapeKey(), "회전할 수 없으면 지금 모양 그대로 고른다.");
    }

    @Test
    @DisplayName("놓을 자리가 없으면 고르지 않고, 점수는 지운 줄을 반영한다")
    void evaluatesBoards() {
        int[][] full = new int[Board.ROWS][Board.COLUMNS];
        for (int[] row : full) java.util.Arrays.fill(row, 1);
        assertNull(ComputerPlayer.bestPlacement(full, new int[][] {{0, 0}}, true, 0));
        assertEquals(-1, ComputerPlayer.dropRow(full, new int[][] {{0, 0}}, 0, 0));

        int[][] empty = new int[Board.ROWS][Board.COLUMNS];
        int[][] oneLine = new int[Board.ROWS][Board.COLUMNS];
        java.util.Arrays.fill(oneLine[Board.ROWS - 1], 1);
        assertEquals(ComputerPlayer.evaluate(empty) + 0.760666, ComputerPlayer.evaluate(oneLine), 1e-9);
        assertEquals(Board.ROWS - 1, ComputerPlayer.dropRow(empty, new int[][] {{0, 0}}, 3, 0));
    }

    @Test
    @DisplayName("게임이 끝났으면 누를 키가 없다")
    void noKeyAfterGameOver() {
        PlayerSession session = new PlayerSession();
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        for (int i = 0; i < 60 && !session.isGameOver(); i++) session.apply(GameAction.HARD_DROP);
        assertNull(new ComputerPlayer().nextAction(session.snapshot()));
        assertThrows(NullPointerException.class, () -> new ComputerPlayer().nextAction(null));
    }

    @Test
    @DisplayName("옆으로 움직이지 못했으면 같은 키를 반복하지 않고 바로 내린다")
    void dropsWhenMoveIsBlocked() {
        PlayerSession session = new PlayerSession();
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        ComputerPlayer computer = new ComputerPlayer();
        GameAction first = null;
        // 회전을 마치고 처음 옆으로 움직이려는 순간을 찾는다.
        for (int i = 0; i < 8; i++) {
            first = computer.nextAction(session.snapshot());
            if (first == GameAction.LEFT || first == GameAction.RIGHT || first == GameAction.HARD_DROP) break;
            session.apply(first);
        }
        if (first == GameAction.HARD_DROP) return;
        // 움직였어야 할 키를 실제로 적용하지 않으면, 막힌 것으로 보고 바로 내린다.
        assertEquals(GameAction.HARD_DROP, computer.nextAction(session.snapshot()));
    }
    @Test
    @DisplayName("키를 다 누르기 전에 블록이 쌓인 곳에 걸려 굳는 자리는 갈 수 없는 자리로 본다")
    void excludesPlacementsThatLockOnTheWay() {
        int[][] board = new int[Board.ROWS][Board.COLUMNS];
        // 왼쪽에 높은 벽(위에서 6행부터)을 세운다. 블록은 4열에서 출발해 0열로 가야 한다.
        for (int row = 6; row < Board.ROWS; row++) board[row][2] = 1;
        java.util.List<int[][]> flat = java.util.List.<int[][]>of(new int[][] {{0, 0}});
        var slow = new ComputerPlayer.Timing(750, 1000);
        var fast = new ComputerPlayer.Timing(750, 100);
        assertEquals(3, ComputerPlayer.reachableRow(board, flat, 0, 4, 0, 0, slow), "느리면 3줄 떨어지는 동안 벽을 넘어 간다.");
        assertEquals(-1, ComputerPlayer.reachableRow(board, flat, 0, 4, 0, 0, fast), "빠르면 벽에 걸린다.");
        assertEquals(0, ComputerPlayer.reachableRow(board, flat, 0, 4, 0, 0,
                new ComputerPlayer.Timing(0, ComputerPlayer.NO_GRAVITY)));
        assertEquals(-1, ComputerPlayer.reachableRow(board, flat, 0, 2, 2, 6, slow), "출발 자리에 놓을 수 없으면 갈 수 없다.");

        assertEquals(0, slow.rowsFallenBefore(0));
        assertEquals(2, slow.rowsFallenBefore(3));
        assertEquals(22, fast.rowsFallenBefore(3));
    }

    @Test
    @DisplayName("낙하 간격과 키 간격 값을 검사한다")
    void validatesTiming() {
        PlayerSession session = new PlayerSession();
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        assertThrows(IllegalArgumentException.class, () -> new ComputerPlayer(-1));
        assertThrows(IllegalArgumentException.class,
                () -> new ComputerPlayer(750).nextAction(session.snapshot(), 0));
        assertNotNull(new ComputerPlayer(750).nextAction(session.snapshot(), session.gravityIntervalMillis()));
    }

    @Test
    @DisplayName("실제 게임처럼 0.75초마다 한 번 누르고 블록이 레벨에 맞춰 떨어져도 블록 40개 이상을 놓는다")
    void playsAtRealSpeed() {
        PlayerSession session = new PlayerSession();
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        ComputerPlayer computer = new ComputerPlayer(750);
        long time = 0;
        long nextDrop = session.gravityIntervalMillis();
        long nextKey = 750;
        int pieces = 0;
        while (time < 600_000 && !session.isGameOver()) {
            time = Math.min(nextDrop, nextKey);
            if (time == nextDrop) {
                session.apply(GameAction.TICK);
                nextDrop = time + session.gravityIntervalMillis();
            }
            if (time == nextKey && !session.isGameOver()) {
                GameAction action = computer.nextAction(session.snapshot(), session.gravityIntervalMillis());
                if (action != null) session.apply(action);
                if (action == GameAction.HARD_DROP) pieces++;
                nextKey = time + 750;
            }
        }
        assertTrue(pieces >= 40, "놓은 블록: " + pieces);
        assertTrue(session.snapshot().totalClearedRows() >= 10, "지운 줄: " + session.snapshot().totalClearedRows());
    }
}
