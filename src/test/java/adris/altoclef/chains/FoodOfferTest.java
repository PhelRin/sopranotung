package adris.altoclef.chains;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// the "shall I get you food" question: asked only mid task, hungry, bag empty, nothing else on food, once per empty spell
// and never twice in ten minutes. #gamer never sees it
public class FoodOfferTest {

    private static final long T0 = 1_000_000_000L;
    private static final long MIN = 60_000L;

    // every guard passing: a user task, hungry at 14, no food at all
    private static FoodOffer.Scene ok() {
        return new FoodOffer.Scene(true, true, false, false, false, true, true, false, false, 0, 14, false, 0);
    }

    private static FoodOffer.Scene with(java.util.function.UnaryOperator<Object[]> f) {
        FoodOffer.Scene s = ok();
        Object[] v = {s.settingOn(), s.userTask(), s.idleTask(), s.gamer(), s.paused(), s.alive(), s.overworld(),
                s.creativeOrSpectator(), s.peaceful(), s.foodScore(), s.hunger(), s.foodHandled(), s.minimumFoodAllowed()};
        v = f.apply(v);
        return new FoodOffer.Scene((boolean) v[0], (boolean) v[1], (boolean) v[2], (boolean) v[3], (boolean) v[4],
                (boolean) v[5], (boolean) v[6], (boolean) v[7], (boolean) v[8], (int) v[9], (int) v[10], (boolean) v[11], (int) v[12]);
    }

    private static FoodOffer.Scene set(int i, Object value) {
        return with(v -> {
            v[i] = value;
            return v;
        });
    }

    @Test
    public void everyGuardPassingAsks() {
        assertTrue(FoodOffer.shouldAsk(ok(), new FoodOffer.Latch(), T0));
    }

    @Test
    public void eachGuardFlipsTheAnswer() {
        FoodOffer.Latch l = new FoodOffer.Latch();
        assertFalse("setting off", FoodOffer.shouldAsk(set(0, false), l, T0));
        assertFalse("no user task", FoodOffer.shouldAsk(set(1, false), l, T0));
        assertFalse("idle task", FoodOffer.shouldAsk(set(2, true), l, T0));
        assertFalse("gamer", FoodOffer.shouldAsk(set(3, true), l, T0));
        assertFalse("paused", FoodOffer.shouldAsk(set(4, true), l, T0));
        assertFalse("dead", FoodOffer.shouldAsk(set(5, false), l, T0));
        assertFalse("nether or end", FoodOffer.shouldAsk(set(6, false), l, T0));
        assertFalse("creative or spectator", FoodOffer.shouldAsk(set(7, true), l, T0));
        assertFalse("peaceful", FoodOffer.shouldAsk(set(8, true), l, T0));
        assertFalse("some food left", FoodOffer.shouldAsk(set(9, 1), l, T0));
        assertFalse("not hungry yet", FoodOffer.shouldAsk(set(10, 15), l, T0));
        assertTrue("very hungry still asks", FoodOffer.shouldAsk(set(10, 0), l, T0));
        assertFalse("the task already gets food", FoodOffer.shouldAsk(set(11, true), l, T0));
        assertFalse("a minimum food setting collects by itself", FoodOffer.shouldAsk(set(12, 10), l, T0));
    }

    @Test
    public void asksOncePerEmptySpell() {
        FoodOffer offer = new FoodOffer();
        FoodOffer.Latch l = offer.latch();
        assertTrue(FoodOffer.shouldAsk(ok(), l, T0));
        offer.open(T0);
        // an hour later, still out of food: same spell, no second ask (a new user task doesn't change that either)
        l.observe(0);
        assertFalse(FoodOffer.shouldAsk(ok(), l, T0 + 60 * MIN));
        // food came back, then ran out again: a new spell, and the ten minutes are long over
        l.observe(6);
        l.observe(0);
        assertTrue(FoodOffer.shouldAsk(ok(), l, T0 + 60 * MIN));
    }

    @Test
    public void neverTwiceInTenMinutes() {
        FoodOffer offer = new FoodOffer();
        FoodOffer.Latch l = offer.latch();
        offer.open(T0);
        // ate the apple it picked up a minute later, out again: a new spell but too soon
        l.observe(4);
        l.observe(0);
        assertFalse(FoodOffer.shouldAsk(ok(), l, T0 + MIN));
        assertFalse(FoodOffer.shouldAsk(ok(), l, T0 + 10 * MIN - 1));
        assertTrue(FoodOffer.shouldAsk(ok(), l, T0 + 10 * MIN));
    }

    @Test
    public void onlyTheOpenQuestionCanBeAnswered() {
        FoodOffer offer = new FoodOffer();
        assertEquals(FoodOffer.Answer.NONE_OPEN, offer.take(null));
        long first = offer.open(T0);
        long second = offer.open(T0 + 20 * MIN);
        assertEquals(FoodOffer.Answer.STALE, offer.take(first));
        assertEquals(FoodOffer.Answer.TAKEN, offer.take(second));
        // answered: a second click on the same button does nothing
        assertEquals(FoodOffer.Answer.NONE_OPEN, offer.take(second));
        long third = offer.open(T0 + 40 * MIN);
        // typed without an id answers whatever is up
        assertEquals(FoodOffer.Answer.TAKEN, offer.take(null));
        assertTrue(third > second);
    }
}
