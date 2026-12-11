package adris.altoclef.chains;

import adris.altoclef.util.helpers.ItemFixture;
import baritone.api.utils.RottenFleshPolicy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// "the only food you have is rotten flesh, eat it or no?": what each answer does to the food pick (and that #gamer never
// notices), when the question goes up, and how a no feeds into the get-food offer and its trip
public class RottenFleshTest {
    private static final FoodChain.FoodChainConfig CONFIG = new FoodChain.FoodChainConfig();
    private static final long T0 = 1_000_000_000L;
    private static final long MIN = 60_000L;

    @BeforeClass
    public static void bootstrap() {
        ItemFixture.boot();
    }

    private static List<ItemStack> inv(Object... itemsAndCounts) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < itemsAndCounts.length; i += 2) {
            stacks.add(new ItemStack((Item) itemsAndCounts[i], (Integer) itemsAndCounts[i + 1]));
        }
        return stacks;
    }

    private static Optional<Item> pick(List<ItemStack> stacks, float hunger, RottenFleshPolicy policy, boolean gamer) {
        return FoodSelector.select(stacks, stack -> true, 20, hunger, 5, CONFIG, policy, gamer).best();
    }

    private static Optional<Item> today(List<ItemStack> stacks, float hunger) {
        return FoodSelector.select(stacks, stack -> true, 20, hunger, 5, CONFIG).best();
    }

    // the bags and hungers the old rule cares about
    private static final List<List<ItemStack>> BAGS = new ArrayList<>();
    private static final float[] HUNGERS = {0, 3, 6, 7, 10, 14, 19};

    private static List<List<ItemStack>> bags() {
        if (BAGS.isEmpty()) {
            BAGS.add(inv(Items.ROTTEN_FLESH, 10));
            BAGS.add(inv(Items.ROTTEN_FLESH, 10, Items.CHORUS_FRUIT, 3));
            BAGS.add(inv(Items.ROTTEN_FLESH, 10, Items.BREAD, 2));
            BAGS.add(inv(Items.ROTTEN_FLESH, 10, Items.CHICKEN, 2));
            BAGS.add(inv(Items.ROTTEN_FLESH, 10, Items.BEEF, 2));
            BAGS.add(inv(Items.ROTTEN_FLESH, 10, Items.SPIDER_EYE, 2, Items.GOLDEN_APPLE, 1));
            BAGS.add(inv(Items.CHORUS_FRUIT, 3));
            BAGS.add(inv(Items.COOKED_BEEF, 3));
        }
        return BAGS;
    }

    @Test
    public void askPicksExactlyWhatItDidBefore() {
        for (List<ItemStack> bag : bags()) {
            for (float h : HUNGERS) {
                assertEquals(bag + " at " + h, today(bag, h), pick(bag, h, RottenFleshPolicy.ASK, false));
            }
        }
    }

    @Test
    public void gamerPicksExactlyWhatItDidBeforeWhateverTheAnswer() {
        for (RottenFleshPolicy policy : RottenFleshPolicy.values()) {
            for (List<ItemStack> bag : bags()) {
                for (float h : HUNGERS) {
                    assertEquals(policy + " " + bag + " at " + h, today(bag, h), pick(bag, h, policy, true));
                }
            }
        }
    }

    @Test
    public void yesEatsItAboveStarvingButOnlyWhenNothingBetter() {
        assertEquals(Optional.of(Items.ROTTEN_FLESH), pick(inv(Items.ROTTEN_FLESH, 10), 14, RottenFleshPolicy.YES, false));
        assertEquals(Optional.of(Items.ROTTEN_FLESH), pick(inv(Items.ROTTEN_FLESH, 10), 7, RottenFleshPolicy.YES, false));
        assertEquals(Optional.of(Items.ROTTEN_FLESH), pick(inv(Items.ROTTEN_FLESH, 10), 3, RottenFleshPolicy.YES, false));
        // anything better still wins: bread, raw meat, even raw chicken
        assertEquals(Optional.of(Items.BREAD), pick(inv(Items.ROTTEN_FLESH, 10, Items.BREAD, 1), 14, RottenFleshPolicy.YES, false));
        assertEquals(Optional.of(Items.BEEF), pick(inv(Items.ROTTEN_FLESH, 10, Items.BEEF, 1), 14, RottenFleshPolicy.YES, false));
        assertEquals(Optional.of(Items.CHICKEN), pick(inv(Items.ROTTEN_FLESH, 10, Items.CHICKEN, 1), 3, RottenFleshPolicy.YES, false));
        // and it still isn't a stockpile
        assertEquals(0, FoodSelector.select(inv(Items.ROTTEN_FLESH, 20), s -> true, 20, 10, 5, CONFIG,
                RottenFleshPolicy.YES, false).foodTotal());
    }

    @Test
    public void noNeverEatsItAndDoesNotBlockChorus() {
        assertTrue(pick(inv(Items.ROTTEN_FLESH, 10), 0, RottenFleshPolicy.NO, false).isEmpty());
        assertTrue(pick(inv(Items.ROTTEN_FLESH, 10), 6, RottenFleshPolicy.NO, false).isEmpty());
        assertTrue(pick(inv(Items.ROTTEN_FLESH, 10), 14, RottenFleshPolicy.NO, false).isEmpty());
        // rotten flesh used to hold chorus fruit back; after a no it is not food at all
        assertEquals(Optional.of(Items.CHORUS_FRUIT), pick(inv(Items.ROTTEN_FLESH, 10, Items.CHORUS_FRUIT, 3), 14, RottenFleshPolicy.NO, false));
        assertEquals(Optional.of(Items.CHORUS_FRUIT), pick(inv(Items.ROTTEN_FLESH, 10, Items.CHORUS_FRUIT, 3), 3, RottenFleshPolicy.NO, false));
        assertEquals(Optional.of(Items.BREAD), pick(inv(Items.ROTTEN_FLESH, 10, Items.BREAD, 1), 3, RottenFleshPolicy.NO, false));
    }

    // the "only rotten flesh" detector

    @Test
    public void onlyRottenFleshIgnoresWhatIsNeverEaten() {
        assertTrue(RottenFleshOffer.onlyRottenFlesh(inv(Items.ROTTEN_FLESH, 4)));
        assertTrue(RottenFleshOffer.onlyRottenFlesh(inv(Items.ROTTEN_FLESH, 4, Items.GOLDEN_APPLE, 2)));
        assertTrue(RottenFleshOffer.onlyRottenFlesh(inv(Items.ROTTEN_FLESH, 4, Items.SPIDER_EYE, 3, Items.PUFFERFISH, 1)));
        assertTrue(RottenFleshOffer.onlyRottenFlesh(inv(Items.ROTTEN_FLESH, 4, Items.COBBLESTONE, 64)));
        assertFalse(RottenFleshOffer.onlyRottenFlesh(inv(Items.ROTTEN_FLESH, 4, Items.CHICKEN, 1)));
        assertFalse(RottenFleshOffer.onlyRottenFlesh(inv(Items.ROTTEN_FLESH, 4, Items.BREAD, 1)));
        assertFalse(RottenFleshOffer.onlyRottenFlesh(inv(Items.ROTTEN_FLESH, 4, Items.CHORUS_FRUIT, 1)));
        assertFalse(RottenFleshOffer.onlyRottenFlesh(inv(Items.SPIDER_EYE, 4)));
        assertFalse(RottenFleshOffer.onlyRottenFlesh(inv()));
    }

    // when the question goes up

    private static RottenFleshOffer.Scene ok() {
        return new RottenFleshOffer.Scene(RottenFleshPolicy.ASK, true, true, false, false, false, true, false, false, 14, true);
    }

    private static RottenFleshOffer.Scene set(int i, Object value) {
        RottenFleshOffer.Scene s = ok();
        Object[] v = {s.policy(), s.autoEat(), s.userTask(), s.idleTask(), s.gamer(), s.paused(), s.alive(),
                s.creativeOrSpectator(), s.peaceful(), s.hunger(), s.onlyRottenFlesh()};
        v[i] = value;
        return new RottenFleshOffer.Scene((RottenFleshPolicy) v[0], (boolean) v[1], (boolean) v[2], (boolean) v[3],
                (boolean) v[4], (boolean) v[5], (boolean) v[6], (boolean) v[7], (boolean) v[8], (int) v[9], (boolean) v[10]);
    }

    @Test
    public void everyGuardPassingAsks() {
        assertTrue(RottenFleshOffer.shouldAsk(ok(), new RottenFleshOffer.Latch(), T0));
    }

    @Test
    public void eachGuardFlipsTheAnswer() {
        RottenFleshOffer.Latch l = new RottenFleshOffer.Latch();
        assertFalse("answered yes", RottenFleshOffer.shouldAsk(set(0, RottenFleshPolicy.YES), l, T0));
        assertFalse("answered no", RottenFleshOffer.shouldAsk(set(0, RottenFleshPolicy.NO), l, T0));
        assertFalse("auto eat off", RottenFleshOffer.shouldAsk(set(1, false), l, T0));
        assertFalse("no user task", RottenFleshOffer.shouldAsk(set(2, false), l, T0));
        assertFalse("idle task", RottenFleshOffer.shouldAsk(set(3, true), l, T0));
        assertFalse("gamer", RottenFleshOffer.shouldAsk(set(4, true), l, T0));
        assertFalse("paused", RottenFleshOffer.shouldAsk(set(5, true), l, T0));
        assertFalse("dead", RottenFleshOffer.shouldAsk(set(6, false), l, T0));
        assertFalse("creative or spectator", RottenFleshOffer.shouldAsk(set(7, true), l, T0));
        assertFalse("peaceful", RottenFleshOffer.shouldAsk(set(8, true), l, T0));
        assertFalse("not hungry yet", RottenFleshOffer.shouldAsk(set(9, 15), l, T0));
        assertTrue("starving still asks", RottenFleshOffer.shouldAsk(set(9, 0), l, T0));
        assertFalse("other food too", RottenFleshOffer.shouldAsk(set(10, false), l, T0));
    }

    @Test
    public void asksOncePerEpisode() {
        RottenFleshOffer offer = new RottenFleshOffer();
        RottenFleshOffer.Latch l = offer.latch();
        offer.open(T0);
        l.observe(true);
        assertFalse(RottenFleshOffer.shouldAsk(ok(), l, T0 + 60 * MIN));
        // picked up bread, ate it, rotten flesh is all there is again: a new episode
        l.observe(false);
        l.observe(true);
        assertTrue(RottenFleshOffer.shouldAsk(ok(), l, T0 + 60 * MIN));
    }

    @Test
    public void neverTwiceInTenMinutes() {
        RottenFleshOffer offer = new RottenFleshOffer();
        RottenFleshOffer.Latch l = offer.latch();
        offer.open(T0);
        l.observe(false);
        l.observe(true);
        assertFalse(RottenFleshOffer.shouldAsk(ok(), l, T0 + MIN));
        assertFalse(RottenFleshOffer.shouldAsk(ok(), l, T0 + 10 * MIN - 1));
        assertTrue(RottenFleshOffer.shouldAsk(ok(), l, T0 + 10 * MIN));
    }

    @Test
    public void buttonsOnlyAnswerTheOpenQuestionTypedAlwaysWorks() {
        RottenFleshOffer offer = new RottenFleshOffer();
        assertEquals(RottenFleshOffer.Answer.NONE_OPEN, offer.take(1L));
        long first = offer.open(T0);
        long second = offer.open(T0 + 20 * MIN);
        assertEquals(RottenFleshOffer.Answer.STALE, offer.take(first));
        assertEquals(RottenFleshOffer.Answer.TAKEN, offer.take(second));
        // a second click on the same button does nothing, so no second reply
        assertEquals(RottenFleshOffer.Answer.NONE_OPEN, offer.take(second));
        // typed it just sets the preference, question or not
        assertEquals(RottenFleshOffer.Answer.TAKEN, offer.take(null));
    }

    @Test
    public void theTwoQuestionsHaveTheirOwnIds() {
        FoodOffer food = new FoodOffer();
        RottenFleshOffer rotten = new RottenFleshOffer();
        long rottenId = rotten.open(T0);
        // the get-food question isn't up, so the rotten flesh button's id answers nothing there
        assertEquals(FoodOffer.Answer.NONE_OPEN, food.take(rottenId));
        long foodId = food.open(T0);
        // and answering the food question leaves the rotten flesh question open
        assertEquals(FoodOffer.Answer.TAKEN, food.take(foodId));
        assertEquals(RottenFleshOffer.Answer.TAKEN, rotten.take(rottenId));
    }

    // after a no: the get-food offer and its trip

    @Test
    public void foodOfferScoreSkipsWhatIsNeverEaten() {
        // spider eyes are no food
        assertEquals(0, FoodOffer.eatableScore(inv(Items.SPIDER_EYE, 5, Items.PUFFERFISH, 2), true));
        // rotten flesh counts until the player says no
        assertEquals(40, FoodOffer.eatableScore(inv(Items.ROTTEN_FLESH, 10), true));
        assertEquals(0, FoodOffer.eatableScore(inv(Items.ROTTEN_FLESH, 10), false));
        assertEquals(5, FoodOffer.eatableScore(inv(Items.ROTTEN_FLESH, 10, Items.BREAD, 1), false));
        // gapples are food the player has
        assertEquals(4, FoodOffer.eatableScore(inv(Items.GOLDEN_APPLE, 1), false));
        assertEquals(40 + 10 + 2, FoodOffer.fullScore(inv(Items.ROTTEN_FLESH, 10, Items.SPIDER_EYE, 5, Items.CHICKEN, 1)));
    }

    // FoodOffer.Scene with everything passing but the food score
    private static FoodOffer.Scene offerScene(int foodScore) {
        return new FoodOffer.Scene(true, true, false, false, false, true, true, false, false, foodScore, 14, false, 0);
    }

    @Test
    public void afterANoRottenFleshIsNoFoodForTheGetFoodOffer() {
        List<ItemStack> bag = inv(Items.ROTTEN_FLESH, 12);
        // not answered (or yes): the flesh is food, nothing to offer
        assertFalse(FoodOffer.shouldAsk(offerScene(FoodOffer.eatableScore(bag, true)), new FoodOffer.Latch(), T0));
        // after a no the bag is empty as far as eating goes, so the offer can go up
        assertTrue(FoodOffer.shouldAsk(offerScene(FoodOffer.eatableScore(bag, false)), new FoodOffer.Latch(), T0));
    }

    @Test
    public void theTripBringsRealFoodWithRottenFleshInTheBag() {
        List<ItemStack> bag = inv(Items.ROTTEN_FLESH, 64);
        int full = FoodOffer.fullScore(bag);
        int eatable = FoodOffer.eatableScore(bag, false);
        int target = FoodChain.requestTarget(FoodOffer.UNITS, full, eatable);
        // CollectFoodTask counts the flesh, so it has to aim past it: done only once 30 points of other food are in
        assertEquals(256 + 30, target);
        assertFalse("not done before it starts", full >= target);
        assertEquals(FoodChain.RequestEnd.KEEP, FoodChain.requestEnd(eatable, FoodOffer.UNITS, true, false, MIN));
        // 6 cooked beef later (48 points), both agree it is done
        List<ItemStack> after = inv(Items.ROTTEN_FLESH, 64, Items.COOKED_BEEF, 6);
        assertTrue(FoodOffer.fullScore(after) >= target);
        assertEquals(FoodChain.RequestEnd.DONE,
                FoodChain.requestEnd(FoodOffer.eatableScore(after, false), FoodOffer.UNITS, true, false, MIN));
        // with rotten flesh still food (not a no) nothing is added: the trip is the same as before
        assertEquals(FoodOffer.UNITS, FoodChain.requestTarget(FoodOffer.UNITS, full, FoodOffer.eatableScore(bag, true)));
        // spider eyes always go on top
        List<ItemStack> eyes = inv(Items.SPIDER_EYE, 5);
        assertEquals(40, FoodChain.requestTarget(FoodOffer.UNITS, FoodOffer.fullScore(eyes), FoodOffer.eatableScore(eyes, true)));
    }
}
