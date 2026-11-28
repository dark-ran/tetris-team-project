package tetris.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tetris.game.BattleMode;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.PlayerSession;

@DisplayName("대전 플레이어별 게임 스레드")
class PlayerGameThreadTest {
    private final PlayerSession session = new PlayerSession();
    private final AtomicInteger updates = new AtomicInteger();
    private final PlayerGameThread thread = new PlayerGameThread(session, updates::incrementAndGet);

    @AfterEach
    void stopThread() {
        thread.stop();
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 2_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) throw new AssertionError("시간 안에 조건을 만족하지 않았습니다.");
            Thread.sleep(10);
        }
    }

    private int pieceColumn() {
        return session.snapshot().currentPiece().column();
    }

    @Test
    @DisplayName("누른 키를 적용하고 화면 갱신을 알린다")
    void appliesPressedKey() throws Exception {
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        thread.start();
        assertTrue(thread.isRunning());
        int before = pieceColumn();

        thread.press(GameAction.LEFT);
        waitUntil(() -> pieceColumn() < before);
        thread.release(GameAction.LEFT);
        waitUntil(() -> updates.get() > 0);
        assertThrows(NullPointerException.class, () -> thread.submit(null));
    }

    @Test
    @DisplayName("짧게 눌렀다 떼면 한 칸만 움직인다")
    void shortTapMovesOnce() throws Exception {
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        thread.start();
        int before = pieceColumn();

        thread.press(GameAction.LEFT);
        waitUntil(() -> pieceColumn() != before);
        thread.release(GameAction.LEFT);
        Thread.sleep(PlayerGameThread.REPEAT_DELAY + 2 * PlayerGameThread.REPEAT_INTERVAL);
        assertEquals(before - 1, pieceColumn());
    }

    @Test
    @DisplayName("키를 누르고 있으면 반복 이동하고, 떼면 멈춘다")
    void repeatsHeldKey() throws Exception {
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        thread.start();
        int before = pieceColumn();

        thread.press(GameAction.RIGHT);
        waitUntil(() -> pieceColumn() >= before + 2);
        thread.release(GameAction.RIGHT);
        Thread.sleep(150);
        int stopped = pieceColumn();
        Thread.sleep(250);
        assertEquals(stopped, pieceColumn());
    }

    @Test
    @DisplayName("일시정지 중에는 입력과 자동 낙하를 받지 않고, 재개하면 다시 받는다")
    void pauseIgnoresInput() throws Exception {
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        thread.start();
        thread.pause();
        assertTrue(thread.isPaused());
        int column = pieceColumn();
        int row = session.snapshot().currentPiece().row();

        thread.press(GameAction.LEFT);
        thread.submit(GameAction.LEFT);
        Thread.sleep(300);
        assertEquals(column, pieceColumn());
        assertEquals(row, session.snapshot().currentPiece().row());

        thread.resume();
        assertFalse(thread.isPaused());
        thread.press(GameAction.LEFT);
        waitUntil(() -> pieceColumn() != column);
        assertNotEquals(column, pieceColumn());
    }

    @Test
    @DisplayName("정지하면 스레드가 끝나고 입력을 받지 않으며, 다시 시작할 수 있다")
    void stopAndRestart() throws Exception {
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        thread.start();
        thread.start();
        thread.stop();
        assertFalse(thread.isRunning());
        Thread.sleep(50);
        int column = pieceColumn();
        thread.press(GameAction.LEFT);
        Thread.sleep(100);
        assertEquals(column, pieceColumn());

        thread.start();
        assertTrue(thread.isRunning());
        thread.clearPressedKeys();
    }

    @Test
    @DisplayName("게임이 끝나면 스레드도 스스로 멈춘다")
    void endsWhenGameOver() throws Exception {
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        thread.start();
        for (int i = 0; i < 60 && !session.isGameOver(); i++) {
            session.apply(GameAction.HARD_DROP);
        }
        assertTrue(session.isGameOver());
        waitUntil(() -> !thread.isRunning());
    }
}
