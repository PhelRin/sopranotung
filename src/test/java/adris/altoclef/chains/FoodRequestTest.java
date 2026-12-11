package adris.altoclef.chains;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

// the yes to the food question: the food chain collects until the bag holds the target, then hands the user's task back.
// it gives up after ten minutes, and drops without a word when the task is gone or became #gamer
public class FoodRequestTest {

    private static final long MIN = 60_000L;

    @Test
    public void keepsCollectingUnderTheTarget() {
        assertEquals(FoodChain.RequestEnd.KEEP, FoodChain.requestEnd(0, 30, true, false, 0));
        assertEquals(FoodChain.RequestEnd.KEEP, FoodChain.requestEnd(29, 30, true, false, 10 * MIN - 1));
    }

    @Test
    public void clearsAtTheTarget() {
        assertEquals(FoodChain.RequestEnd.DONE, FoodChain.requestEnd(30, 30, true, false, MIN));
        assertEquals(FoodChain.RequestEnd.DONE, FoodChain.requestEnd(48, 30, true, false, MIN));
    }

    @Test
    public void givesUpAfterTenMinutes() {
        assertEquals(FoodChain.RequestEnd.TIMED_OUT, FoodChain.requestEnd(12, 30, true, false, 10 * MIN));
    }

    @Test
    public void dropsWhenTheTaskIsGoneOrGamer() {
        assertEquals(FoodChain.RequestEnd.TASK_GONE, FoodChain.requestEnd(0, 30, false, false, MIN));
        assertEquals(FoodChain.RequestEnd.TASK_GONE, FoodChain.requestEnd(0, 30, true, true, MIN));
        // gamer wins over a full bag too: no "back to the task" line for a task that isn't the one we left
        assertEquals(FoodChain.RequestEnd.TASK_GONE, FoodChain.requestEnd(30, 30, true, true, MIN));
    }
}
