package tetris.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("여러 명 대전 규칙")
class MultiBattleRulesTest {
    @Test
    @DisplayName("공격은 다음 순서의 남아 있는 플레이어에게 간다")
    void attackGoesToNextAlivePlayer() {
        boolean[] out = new boolean[4];
        assertEquals(1, MultiBattleRules.attackTarget(0, out));
        assertEquals(0, MultiBattleRules.attackTarget(3, out));
        out[1] = true;
        assertEquals(2, MultiBattleRules.attackTarget(0, out));
        out[2] = true;
        out[3] = true;
        assertEquals(-1, MultiBattleRules.attackTarget(0, out));
        assertThrows(IndexOutOfBoundsException.class, () -> MultiBattleRules.attackTarget(4, out));
    }

    @Test
    @DisplayName("한 명만 남으면 승리, 모두 끝나면 무승부, 둘 이상 남으면 진행 중")
    void lastPlayerStandingWins() {
        long[] scores = {10, 20, 30};
        assertFalse(MultiBattleRules.decide(new boolean[3], scores, false).finished());
        var winner = MultiBattleRules.decide(new boolean[] {true, false, true}, scores, false);
        assertTrue(winner.finished());
        assertEquals(1, winner.winner());
        assertFalse(winner.isDraw());
        assertTrue(MultiBattleRules.decide(new boolean[] {true, true, true}, scores, false).isDraw());
        assertThrows(IllegalArgumentException.class,
                () -> MultiBattleRules.decide(new boolean[2], scores, false));
    }

    @Test
    @DisplayName("시간이 다 되면 남은 플레이어 중 점수가 가장 높은 쪽이 이기고, 같으면 무승부")
    void timeUpPicksHighestSurvivor() {
        boolean[] out = {false, false, true};
        assertEquals(1, MultiBattleRules.decide(out, new long[] {10, 50, 99}, true).winner());
        assertTrue(MultiBattleRules.decide(out, new long[] {50, 50, 99}, true).isDraw());
    }

    @Test
    @DisplayName("순위는 남은 플레이어(점수 순) 다음에 늦게 탈락한 순서다")
    void rankingOrdersSurvivorsThenLateEliminations() {
        boolean[] out = {true, false, true, false};
        long[] scores = {5, 10, 7, 30};
        assertEquals(List.of(3, 1, 2, 0), MultiBattleRules.ranking(out, scores, List.of(0, 2)));
        assertEquals(List.of(1, 0), MultiBattleRules.ranking(new boolean[] {true, false},
                new long[] {1, 1}, List.of()));
    }
}
