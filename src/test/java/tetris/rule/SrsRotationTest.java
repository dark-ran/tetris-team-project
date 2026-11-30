package tetris.rule;

import static org.junit.jupiter.api.Assertions.*;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.EnumSource;
import tetris.board.Board;
import tetris.piece.ItemType;
import tetris.piece.PieceType;
import tetris.piece.Tetromino;

class SrsRotationTest {
    @ParameterizedTest
    @MethodSource("boundaryCases")
    void usesTheSrsCandidateOrderAtWallsAndFloors(PieceType type, int turns, int row,
            int column, int expectedRow, int expectedColumn) {
        Board board = new Board();
        Tetromino piece = rotated(type, turns);
        assertTrue(board.canPlace(piece, row, column));
        var placed = SrsRotation.clockwise(board, piece, row, column).orElseThrow();
        assertEquals(expectedRow, placed.row());
        assertEquals(expectedColumn, placed.column());
        assertEquals((turns + 1) % 4, placed.piece().rotationState());
        assertTrue(board.canPlace(placed.piece(), placed.row(), placed.column()));
        assertArrayEquals(new int[20][10], board.snapshot());
        assertEquals(turns, piece.rotationState());
    }

    static Stream<Arguments> boundaryCases() {
        return Stream.of(
                Arguments.of(PieceType.T, 0, 18, 3, 17, 2),
                Arguments.of(PieceType.T, 1, 5, -1, 5, 0),
                Arguments.of(PieceType.T, 3, 5, 8, 5, 7),
                Arguments.of(PieceType.I, 0, 18, 3, 16, 4),
                Arguments.of(PieceType.I, 1, 5, 7, 5, 6),
                Arguments.of(PieceType.I, 2, 17, 3, 16, 5),
                Arguments.of(PieceType.I, 3, 5, -1, 5, 0),
                Arguments.of(PieceType.I, 0, -1, 3, 0, 3));
    }

    @ParameterizedTest
    @EnumSource(value = PieceType.class, names = {"J", "L", "S", "T", "Z"})
    void normalPiecesUseTheSameFloorKick(PieceType type) {
        Board board = new Board();
        var placed = SrsRotation.clockwise(board, new Tetromino(type), 18, 3).orElseThrow();
        assertEquals(17, placed.row());
        assertEquals(2, placed.column());
        assertTrue(board.canPlace(placed.piece(), placed.row(), placed.column()));
    }

    @Test
    void stackObstructionUsesTheFirstFreeKickAndDoesNotOverwriteFixedCells() {
        Board board = new Board();
        Tetromino piece = new Tetromino(PieceType.T);
        board.lock(new Tetromino(PieceType.SINGLE), 7, 4);
        int[][] before = board.snapshot();
        var placed = SrsRotation.clockwise(board, piece, 5, 3).orElseThrow();
        assertEquals(5, placed.row());
        assertEquals(2, placed.column());
        assertArrayEquals(before, board.snapshot());
    }

    @Test
    void halfTurnedPieceKicksRightAroundAnOverhang() {
        Board board = new Board();
        board.lock(new Tetromino(PieceType.SINGLE), 5, 4);
        var placed = SrsRotation.clockwise(board, rotated(PieceType.T, 2), 5, 3).orElseThrow();
        assertEquals(5, placed.row());
        assertEquals(4, placed.column());
        assertEquals(3, placed.piece().rotationState());
    }

    @Test
    void usesTheLastCandidateOnlyAfterTheFirstFourAreBlocked() {
        Board board = new Board();
        board.lock(new Tetromino(PieceType.SINGLE), 7, 4);
        board.lock(new Tetromino(PieceType.SINGLE), 5, 3);
        int[][] before = board.snapshot();
        var placed = SrsRotation.clockwise(board, new Tetromino(PieceType.T), 5, 3).orElseThrow();
        assertEquals(7, placed.row());
        assertEquals(2, placed.column());
        assertArrayEquals(before, board.snapshot());
    }

    @Test
    void noCandidateFitsSoTheBoardAndOriginalPieceStayUnchanged() {
        Board board = new Board();
        Tetromino piece = new Tetromino(PieceType.T).withItem(ItemType.LINE_CLEAR, 0);
        for (int row = 0; row < Board.ROWS; row++) {
            for (int column = 0; column < Board.COLUMNS; column++) {
                boolean current = false;
                for (int[] cell : piece.cells()) {
                    current |= row == 8 + cell[0] && column == 3 + cell[1];
                }
                if (!current) board.lock(new Tetromino(PieceType.SINGLE), row, column);
            }
        }
        int[][] before = board.snapshot();
        assertTrue(board.canPlace(piece, 8, 3));
        assertTrue(SrsRotation.clockwise(board, piece, 8, 3).isEmpty());
        assertArrayEquals(before, board.snapshot());
        assertEquals(0, piece.rotationState());
        assertTrue(piece.hasItemAt(0, 1));
    }

    @Test
    void squareWithAnLItemRotatesItsMarkInPlaceAndPlainSquareDoesNotMove() {
        Board board = new Board();
        Tetromino square = new Tetromino(PieceType.O);
        assertTrue(SrsRotation.clockwise(board, square, 18, 8).isEmpty());
        var placed = SrsRotation.clockwise(board, square.withItem(ItemType.LINE_CLEAR, 0), 18, 8)
                .orElseThrow();
        assertEquals(18, placed.row());
        assertEquals(8, placed.column());
        assertTrue(placed.piece().hasItemAt(0, 1));
    }

    private static Tetromino rotated(PieceType type, int turns) {
        Tetromino piece = new Tetromino(type);
        for (int turn = 0; turn < turns; turn++) piece = piece.rotateClockwise();
        return piece;
    }
}
