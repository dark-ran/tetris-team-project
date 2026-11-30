package tetris.loop;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tetris.game.BattleMode;
import tetris.game.Difficulty;
import tetris.game.GameAction;
import tetris.game.PlayerSession;
import tetris.game.GameEngine;
import tetris.game.CenteredPieceSpawnPolicy;
import tetris.piece.PieceQueue;
import tetris.piece.PieceType;
import tetris.piece.Tetromino;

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
    @Test
    @DisplayName("두 플레이어 스레드가 각자 누른 키를 동시에 반복하고, 일시정지 중 입력은 버린다")
    void bothPlayersRepeatTheirOwnHeldKeys() throws Exception {
        PlayerSession first = started();
        PlayerSession second = started();
        PlayerGameThread one = new PlayerGameThread(first, () -> { });
        PlayerGameThread two = new PlayerGameThread(second, () -> { });
        int firstColumn = first.snapshot().currentPiece().column();
        int secondColumn = second.snapshot().currentPiece().column();
        try {
            one.start();
            two.start();
            one.press(GameAction.LEFT);
            two.press(GameAction.RIGHT);
            waitUntil(() -> first.snapshot().currentPiece().column() <= firstColumn - 2
                    && second.snapshot().currentPiece().column() >= secondColumn + 2);
            one.release(GameAction.LEFT);
            two.release(GameAction.RIGHT);
            one.pause();
            two.pause();
            Thread.sleep(50);
            int frozenFirst = first.snapshot().currentPiece().column();
            int frozenSecond = second.snapshot().currentPiece().column();
            one.press(GameAction.RIGHT);
            two.submit(GameAction.LEFT);
            Thread.sleep(150);
            assertEquals(frozenFirst, first.snapshot().currentPiece().column());
            assertEquals(frozenSecond, second.snapshot().currentPiece().column());
        } finally {
            one.stop();
            two.stop();
        }
    }

    @Test
    @DisplayName("바로 내리기는 길게 눌러도 한 번만 실행된다")
    void holdingHardDropDoesNotRepeat() throws Exception {
        session.start(BattleMode.NORMAL, Difficulty.NORMAL);
        thread.start();
        thread.press(GameAction.HARD_DROP);
        waitUntil(() -> session.score() > 0);
        int[][] locked = session.snapshot().boardCells();
        thread.press(GameAction.HARD_DROP);
        Thread.sleep(250);
        assertArrayEquals(locked, session.snapshot().boardCells());
        thread.release(GameAction.HARD_DROP);
        long score = session.score();
        thread.press(GameAction.HARD_DROP);
        waitUntil(() -> session.score() > score);
    }

    @Test
    @DisplayName("키를 누르지 않아도 자동으로 내려오고, 화면 갱신은 EDT에서 알린다")
    void gravityUpdatesOnEdt() throws Exception {
        PlayerSession own = started();
        AtomicBoolean updated = new AtomicBoolean();
        AtomicBoolean allOnEdt = new AtomicBoolean(true);
        PlayerGameThread worker = new PlayerGameThread(own, () -> {
            if (!SwingUtilities.isEventDispatchThread()) allOnEdt.set(false);
            updated.set(true);
        });
        int row = own.snapshot().currentPiece().row();
        try {
            worker.start();
            waitUntil(() -> own.snapshot().currentPiece().row() > row && updated.get());
            assertTrue(allOnEdt.get());
        } finally {
            worker.stop();
        }
    }

    private static PlayerSession started() {
        PlayerSession started = new PlayerSession();
        started.start(BattleMode.NORMAL, Difficulty.NORMAL);
        return started;
    }

    @ParameterizedTest
    @MethodSource("battleModesAndDifficulties")
    void bothPlayerThreadsApplySpawnRotationAndWallKicksInEveryBattleMode(
            BattleMode mode, Difficulty difficulty) throws Exception {
        PlayerSession first = straightSession(mode, difficulty);
        PlayerSession second = straightSession(mode, difficulty);
        PlayerGameThread one = new PlayerGameThread(first, () -> {});
        PlayerGameThread two = new PlayerGameThread(second, () -> {});
        try {
            one.start();
            two.start();
            for (PlayerGameThread worker : new PlayerGameThread[] {one, two}) {
                worker.submit(GameAction.ROTATE_CLOCKWISE);
                for (int i = 0; i < 4; i++) worker.submit(GameAction.RIGHT);
                worker.submit(GameAction.ROTATE_CLOCKWISE);
            }
            waitUntil(() -> first.snapshot().currentPiece().column() == 6
                    && first.snapshot().currentPiece().cells()[0][0] == 2
                    && second.snapshot().currentPiece().column() == 6
                    && second.snapshot().currentPiece().cells()[0][0] == 2);
            one.pause();
            two.pause();
            for (PlayerSession player : new PlayerSession[] {first, second}) {
                var snapshot = player.snapshot();
                assertEquals(mode, snapshot.mode());
                assertEquals(2, snapshot.currentPiece().cells()[0][0]);
                assertTrue(snapshot.currentPiece().row() >= 0);
                assertArrayEquals(new int[20][10], snapshot.boardCells());
            }
        } finally {
            one.stop();
            two.stop();
        }
    }

    static Stream<Arguments> battleModesAndDifficulties() {
        return Stream.of(BattleMode.values()).flatMap(mode -> Stream.of(Difficulty.values())
                .map(difficulty -> Arguments.of(mode, difficulty)));
    }

    private static PlayerSession straightSession(BattleMode mode, Difficulty difficulty) {
        PlayerSession player = new PlayerSession(new GameEngine(
                () -> PieceQueue.generatedBy(() -> new Tetromino(PieceType.I), 1),
                new CenteredPieceSpawnPolicy()));
        player.start(mode, difficulty);
        return player;
    }
}
