package tetris.loop;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import tetris.game.BattleMode;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.PlayerSession;

class PlayerGameThreadTest {
    @Test
    void bothPlayersRepeatTheirOwnHeldKeysAndPauseDiscardsInput() throws Exception {
        PlayerSession first = session();
        PlayerSession second = session();
        PlayerGameThread one = new PlayerGameThread(first, () -> {});
        PlayerGameThread two = new PlayerGameThread(second, () -> {});
        int firstColumn = first.snapshot().currentPiece().column();
        int secondColumn = second.snapshot().currentPiece().column();
        try {
            one.start();
            two.start();
            one.press(GameAction.LEFT);
            two.press(GameAction.RIGHT);
            await(() -> first.snapshot().currentPiece().column() <= firstColumn - 2
                    && second.snapshot().currentPiece().column() >= secondColumn + 2);
            one.release(GameAction.LEFT);
            two.release(GameAction.RIGHT);
            one.pause();
            two.pause();
            assertTrue(one.isPaused());
            assertTrue(two.isPaused());
            // Allow an already executing action to finish before inspecting the frozen state.
            Thread.sleep(50);
            int frozenFirst = first.snapshot().currentPiece().column();
            int frozenSecond = second.snapshot().currentPiece().column();
            one.press(GameAction.RIGHT);
            two.submit(GameAction.LEFT);
            Thread.sleep(150);
            assertEquals(frozenFirst, first.snapshot().currentPiece().column());
            assertEquals(frozenSecond, second.snapshot().currentPiece().column());
            one.resume();
            two.resume();
            one.submit(GameAction.RIGHT);
            two.submit(GameAction.LEFT);
            await(() -> first.snapshot().currentPiece().column() == frozenFirst + 1
                    && second.snapshot().currentPiece().column() == frozenSecond - 1);
        } finally {
            one.stop();
            two.stop();
        }
    }

    @Test
    void holdingHardDropDoesNotDropMorePiecesUntilReleased() throws Exception {
        PlayerSession session = session();
        PlayerGameThread worker = new PlayerGameThread(session, () -> {});
        try {
            worker.start();
            worker.press(GameAction.HARD_DROP);
            await(() -> session.score() > 0);
            int[][] locked = session.snapshot().boardCells();
            worker.press(GameAction.HARD_DROP);
            Thread.sleep(250);
            assertArrayEquals(locked, session.snapshot().boardCells());
            worker.release(GameAction.HARD_DROP);
            long score = session.score();
            worker.press(GameAction.HARD_DROP);
            await(() -> session.score() > score);
        } finally {
            worker.stop();
        }
    }

    @Test
    void gravityRunsWithoutKeysAndUpdatesAreDeliveredOnTheEdt() throws Exception {
        PlayerSession session = session();
        AtomicBoolean updated = new AtomicBoolean();
        AtomicBoolean allOnEdt = new AtomicBoolean(true);
        PlayerGameThread worker = new PlayerGameThread(session, () -> {
            if (!SwingUtilities.isEventDispatchThread()) allOnEdt.set(false);
            updated.set(true);
        });
        int row = session.snapshot().currentPiece().row();
        try {
            worker.start();
            worker.start();
            await(() -> session.snapshot().currentPiece().row() > row && updated.get());
            assertTrue(worker.isRunning());
            assertTrue(allOnEdt.get());
        } finally {
            worker.stop();
        }
        assertFalse(worker.isRunning());
        long stoppedScore = session.score();
        worker.press(GameAction.HARD_DROP);
        worker.submit(GameAction.HARD_DROP);
        Thread.sleep(50);
        assertEquals(stoppedScore, session.score());
    }

    private static PlayerSession session() {
        PlayerSession session = new PlayerSession();
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        return session;
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(10);
        assertTrue(condition.getAsBoolean(), "Player thread did not reach the expected state");
    }
}
