package tetris.rule;

import java.util.Objects;
import tetris.game.GameActionResult;
import tetris.game.GameState;

/** 1인·로컬 대전·LAN 대전에서 공유하는 점수와 진행 계산. 엔진·타이머를 변경하지 않는다. */
public final class GameProgression {
    private final ScoreSystem scores = new ScoreSystem();
    private final SpeedSystem speed = new SpeedSystem();

    public record Progress(long score, int level, long intervalMillis) { }

    public Progress start(GameState state) {
        return calculate(Objects.requireNonNull(state), 0);
    }

    /** 점수 허용과 가속 여부는 행동 전 상태, 다음 레벨과 속도는 행동 후 상태를 기준으로 한다. */
    public Progress afterAction(GameState before, GameState after, GameActionResult result,
            long previousIntervalMillis) {
        Objects.requireNonNull(before);
        Objects.requireNonNull(after);
        Objects.requireNonNull(result);
        boolean awardsScore = before.currentPiece() != null
                && PieceRules.forPiece(before.currentPiece()).awardsScore();
        long gained = awardsScore
                ? (long) scores.onDrop(result.droppedRows(),
                        previousIntervalMillis < SpeedSystem.INITIAL_INTERVAL_MILLIS)
                  + scores.onLineClear(result.clearedRows(), result.lineScoreMultiplier())
                : 0;
        return calculate(after, Math.addExact(before.score(), gained));
    }

    private Progress calculate(GameState state, long score) {
        return new Progress(score, speed.level(state.spawnedPieces(), state.totalClearedRows()),
                speed.gravityIntervalMillis(state.spawnedPieces(), state.totalClearedRows(), state.difficulty()));
    }
}
