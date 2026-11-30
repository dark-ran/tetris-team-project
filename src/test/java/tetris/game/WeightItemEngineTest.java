package tetris.game;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tetris.board.Board;
import tetris.piece.ItemType;
import tetris.piece.PieceQueue;
import tetris.piece.PieceType;
import tetris.piece.Tetromino;

class WeightItemEngineTest {
    @ParameterizedTest @EnumSource(value = GameAction.class, names = {"TICK", "DOWN", "HARD_DROP"})
    void crushesThePathAndLeavesItsSixCellsOnTheFloorWithoutClearingRows(GameAction action) {
        GameEngine engine = sequence(new Tetromino(PieceType.O), Tetromino.weight());
        engine.newGame(GameMode.ITEM);
        moveToColumn(engine, 4);
        engine.apply(GameAction.HARD_DROP);
        Tetromino weight = engine.state().currentPiece();
        assertEquals(ItemType.WEIGHT, weight.itemType());
        assertEquals(18, engine.state().landingRow());
        int[][] before = engine.state().board().snapshot();
        for (int i = 0; i < 3; i++) engine.state();
        assertArrayEquals(before, engine.state().board().snapshot(), "착지 위치 조회는 블록을 지우지 않는다.");
        assertTrue(engine.apply(GameAction.LEFT).changed());
        assertTrue(engine.apply(GameAction.RIGHT).changed());
        assertFalse(engine.apply(GameAction.ROTATE_CLOCKWISE).changed());
        int steps = 0;
        while (engine.state().currentPiece() == weight) {
            assertEquals(0, engine.apply(action).clearedRows());
            assertTrue(++steps <= 20);
        }
        assertWeightOnFloor(engine.state().board(), 3);
        assertEquals(0, engine.state().totalClearedRows());
        assertEquals(ItemType.NONE, engine.state().currentPiece().itemType());
        assertTrue(engine.apply(GameAction.LEFT).changed(), "다음 일반 블록은 다시 좌우로 움직인다.");
    }

    @Test void contactLocksHorizontalMovementEvenAfterTheObstacleIsGone() {
        Tetromino square = new Tetromino(PieceType.O);
        GameEngine engine = sequence(square, square, square, square, square,
                new Tetromino(PieceType.I), Tetromino.weight());
        engine.newGame(GameMode.ITEM);
        for (int i = 0; i < 6; i++) {
            moveToColumn(engine, 0);
            engine.apply(GameAction.HARD_DROP);
        }
        moveToColumn(engine, 2);
        for (int i = 0; i < 7; i++) engine.apply(GameAction.TICK);
        assertEquals(7, engine.state().currentRow());
        assertFalse(engine.apply(GameAction.LEFT).changed());
        assertFalse(engine.apply(GameAction.RIGHT).changed());
        engine.apply(GameAction.TICK);
        assertTrue(engine.state().board().canPlace(engine.state().currentPiece(), 9, 2));
        assertFalse(engine.apply(GameAction.LEFT).changed(), "아래가 비어도 최초 접촉 상태를 유지한다.");
        assertFalse(engine.apply(GameAction.RIGHT).changed());
        engine.apply(GameAction.HARD_DROP);
        int[][] remaining = engine.state().board().snapshot();
        assertEquals(28, Arrays.stream(remaining).flatMapToInt(Arrays::stream).filter(v -> v != 0).count());
        for (int row = 10; row < 20; row++) {
            assertEquals(PieceType.O.cellValue(), remaining[row][0]);
            assertEquals(PieceType.O.cellValue(), remaining[row][1]);
            for (int col = 2; col < 10; col++) {
                boolean weightCell = row == 18 && (col == 3 || col == 4)
                        || row == 19 && col <= 5;
                assertEquals(weightCell ? PieceType.I.cellValue() : 0, remaining[row][col]);
                assertEquals(weightCell ? ItemType.WEIGHT : ItemType.NONE,
                        engine.state().board().itemAt(row, col));
            }
        }
        assertEquals(PieceType.I.cellValue(), remaining[9][0]);
        assertEquals(PieceType.I.cellValue(), remaining[9][1]);
    }

    @Test void landedWeightBlocksTheNextPieceAndItsCellsClearWithACompletedRow() {
        GameEngine engine = sequence(Tetromino.weight(), Tetromino.singleCell(),
                Tetromino.singleCell(), Tetromino.singleCell(), Tetromino.singleCell(),
                Tetromino.singleCell(), Tetromino.singleCell());
        engine.newGame(GameMode.ITEM);
        engine.apply(GameAction.HARD_DROP);
        assertWeightOnFloor(engine.state().board(), 3);
        moveToColumn(engine, 4);
        assertEquals(17, engine.state().landingRow(), "다음 블록은 고정된 W 위에 착지해야 한다.");

        for (int column : new int[] {0, 1, 2, 7, 8, 9}) {
            moveToColumn(engine, column);
            GameActionResult result = engine.apply(GameAction.HARD_DROP);
            assertEquals(column == 9 ? 1 : 0, result.clearedRows());
        }
        assertEquals(1, engine.state().totalClearedRows());
        Board board = engine.state().board();
        int[][] expected = new int[20][10];
        expected[19][4] = expected[19][5] = PieceType.I.cellValue();
        assertArrayEquals(expected, board.snapshot());
        for (int column = 0; column < 10; column++) {
            assertEquals(column == 4 || column == 5 ? ItemType.WEIGHT : ItemType.NONE,
                    board.itemAt(19, column));
            assertEquals(ItemType.NONE, board.itemAt(18, column));
        }
        engine.newGame(GameMode.ITEM);
        assertArrayEquals(new int[20][10], engine.state().board().snapshot());
    }

    private static void assertWeightOnFloor(Board board, int column) {
        int[][] expected = new int[20][10];
        for (int[] cell : Tetromino.weight().cells()) {
            expected[18 + cell[0]][column + cell[1]] = PieceType.I.cellValue();
            assertEquals(ItemType.WEIGHT, board.itemAt(18 + cell[0], column + cell[1]));
        }
        assertArrayEquals(expected, board.snapshot());
    }

    @Test void landedWeightIsKeptInBattleSnapshotsAndLanMessagesWithoutScoringOrAttacking() throws Exception {
        GameEngine engine = sequence(Tetromino.weight(), new Tetromino(PieceType.I));
        PlayerSession session = new PlayerSession(engine);
        session.start(BattleMode.ITEM, Difficulty.NORMAL);
        assertTrue(session.apply(GameAction.HARD_DROP).attackLines().isEmpty());
        assertEquals(0, session.score());
        assertWeightOnFloor(engine.state().board(), 3);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        LanSnapshotCodec.write(new DataOutputStream(bytes), session.snapshot());
        PlayerSnapshot decoded = LanSnapshotCodec.read(
                new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), BattleMode.ITEM);
        assertArrayEquals(engine.state().board().snapshot(), decoded.boardCells());
        for (int[] cell : Tetromino.weight().cells()) {
            assertEquals(ItemType.WEIGHT, decoded.itemAt(18 + cell[0], 3 + cell[1]));
        }
        assertEquals(0, decoded.score());
        assertEquals(0, decoded.totalClearedRows());
    }

    private static GameEngine sequence(Tetromino... pieces) {
        return new GameEngine(() -> {
            AtomicInteger index = new AtomicInteger();
            return PieceQueue.generatedBy(() -> index.get() < pieces.length
                    ? pieces[index.getAndIncrement()] : new Tetromino(PieceType.I), 1);
        }, new CenteredPieceSpawnPolicy());
    }

    private static void moveToColumn(GameEngine engine, int column) {
        while (engine.state().currentColumn() != column) {
            assertTrue(engine.apply(engine.state().currentColumn() < column
                    ? GameAction.RIGHT : GameAction.LEFT).changed());
        }
    }

    @ParameterizedTest
    @EnumSource(value = GameAction.class, names = {"TICK", "DOWN", "HARD_DROP"})
    void weightClearsTheRowItCompletesImmediatelyAndKeepsTheRemainingBody(GameAction action) {
        Tetromino single = Tetromino.singleCell();
        GameEngine engine = sequence(single, single, single, single, single, single,
                Tetromino.weight());
        engine.newGame(GameMode.ITEM);
        for (int column : new int[] {0, 1, 2, 7, 8, 9}) {
            moveToColumn(engine, column);
            engine.apply(GameAction.HARD_DROP);
        }
        Tetromino weight = engine.state().currentPiece();
        GameActionResult result;
        do {
            result = engine.apply(action);
        } while (engine.state().currentPiece() == weight);
        assertEquals(1, result.clearedRows());
        assertTrue(result.attackLines().isEmpty());
        assertEquals(1, engine.state().totalClearedRows());
        assertTrue(engine.state().board().fullRows().isEmpty());
        int[][] expected = new int[20][10];
        expected[19][4] = expected[19][5] = PieceType.I.cellValue();
        assertArrayEquals(expected, engine.state().board().snapshot());
        assertEquals(ItemType.WEIGHT, engine.state().board().itemAt(19, 4));
        assertEquals(ItemType.WEIGHT, engine.state().board().itemAt(19, 5));
        assertEquals(java.util.List.of(19), engine.lineClear().rows());
        assertEquals(ItemType.WEIGHT, engine.lineClear().itemAt(19, 3));
        assertEquals(ItemType.WEIGHT, engine.lineClear().itemAt(18, 4));
    }

    @Test void tenthCompletedRowFromAWeightAwardsTheNextItemWithoutScoreOrAttack() throws Exception {
        GameEngine engine = WeightCompletionSupport.engine(9, true);
        PlayerSession player = new PlayerSession(engine);
        player.start(BattleMode.ITEM, Difficulty.HARD);
        WeightCompletionSupport.prepare(engine, 9, true);
        assertEquals(9, player.snapshot().totalClearedRows());
        assertEquals(ItemType.WEIGHT, player.snapshot().currentPiece().itemType());
        long score = player.score();
        GameActionResult result = player.apply(GameAction.HARD_DROP);
        assertEquals(1, result.clearedRows());
        assertEquals(10, player.snapshot().totalClearedRows());
        assertEquals(score, player.score());
        assertTrue(result.attackLines().isEmpty());
        assertNotEquals(ItemType.NONE, player.snapshot().nextPiece().itemType());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        LanSnapshotCodec.write(new DataOutputStream(bytes), player.snapshot());
        PlayerSnapshot remote = LanSnapshotCodec.read(
                new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), BattleMode.ITEM);
        assertEquals(10, remote.totalClearedRows());
        assertEquals(java.util.List.of(19), remote.lineClear().rows());
        assertEquals(ItemType.WEIGHT, remote.itemAt(19, 4));
        assertEquals(ItemType.WEIGHT, remote.lineClear().itemAt(19, 3));
    }
}
