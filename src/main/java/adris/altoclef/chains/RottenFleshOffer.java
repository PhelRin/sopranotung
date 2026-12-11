package adris.altoclef.chains;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.speedrun.gamer.GamerTask;
import adris.altoclef.util.helpers.FoodHelper;
import baritone.Baritone;
import baritone.altoclef.AltoClefBridge;
import baritone.api.utils.RottenFleshPolicy;
import baritone.command.defaults.ExecutionControlCommands;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;

// "the only food you have is rotten flesh, shall I eat it?" while a user task runs, until the player answers once
// (altoRottenFleshPolicy goes from ASK to YES or NO and is saved). same shape as FoodOffer, with its own ids and latch so
// a click on one question can never answer the other. #gamer is left alone: it keeps its own food rules
public final class RottenFleshOffer {

    public static final int ASK_AT_HUNGER = 14;
    public static final long GAP_MS = 10 * 60 * 1000L;
    // must stay the same as FoodOffer's: both count from the same first tick, so they check on the same tick and
    // FoodOffer can hold off when this one just asked
    private static final int CHECK_EVERY_TICKS = 20;
    private static final long NEVER = Long.MIN_VALUE;

    public static final String YES_REPLY = "Okay, I'll eat rotten flesh when you're hungry. You can change this in settings.";
    public static final String NO_REPLY = "Okay, I won't eat rotten flesh. You can change this in settings.";

    // everything shouldAsk looks at, read off the game once a check
    public record Scene(RottenFleshPolicy policy, boolean autoEat, boolean userTask, boolean idleTask, boolean gamer,
                        boolean paused, boolean alive, boolean creativeOrSpectator, boolean peaceful, int hunger,
                        boolean onlyRottenFlesh) {
    }

    // the "already asked" memory. an episode is one stretch of "rotten flesh is all the food there is"
    public static final class Latch {
        boolean askedThisEpisode;
        long lastAskAt = NEVER;

        void observe(boolean onlyRottenFlesh) {
            if (!onlyRottenFlesh) {
                askedThisEpisode = false;
            }
        }

        void asked(long now) {
            askedThisEpisode = true;
            lastAskAt = now;
        }
    }

    public static boolean shouldAsk(Scene s, Latch latch, long now) {
        if (s.policy() != RottenFleshPolicy.ASK || !s.autoEat()) return false;
        if (!s.userTask() || s.idleTask() || s.gamer()) return false;
        if (s.paused() || !s.alive() || s.creativeOrSpectator() || s.peaceful()) return false;
        if (s.hunger() > ASK_AT_HUNGER || !s.onlyRottenFlesh()) return false;
        if (latch.askedThisEpisode) return false;
        return latch.lastAskAt == NEVER || now - latch.lastAskAt >= GAP_MS;
    }

    // rotten flesh in the bag and nothing else the food chain would eat. pufferfish, spider eyes and the like (never eaten)
    // and gapples (kept for fights) don't count as other food; raw meat, raw chicken, chorus fruit and anything normal do
    public static boolean onlyRottenFlesh(Iterable<ItemStack> stacks) {
        boolean rotten = false;
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) continue;
            switch (FoodHelper.kindOf(stack.getItem())) {
                case ROTTEN_FLESH -> rotten = true;
                case NORMAL, CHORUS_FRUIT -> {
                    return false;
                }
                default -> {
                }
            }
        }
        return rotten;
    }

    private final Latch _latch = new Latch();
    private int _ticks;
    // the question that is up. 0 = none. a click from an older question carries an older id
    private long _openId;
    private long _nextId = 1;

    // true when the question went up on this tick
    public boolean tick(AltoClef mod) {
        if (++_ticks < CHECK_EVERY_TICKS) return false;
        _ticks = 0;
        if (!AltoClef.inGame()) return false;
        LocalPlayer player = mod.getPlayer();
        if (player == null) return false;
        boolean only = onlyRottenFlesh(mod.getItemStorage().getItemStacksPlayerInventory(true));
        _latch.observe(only);
        UserTaskChain user = mod.getUserTaskChain();
        Scene scene = new Scene(Baritone.settings().altoRottenFleshPolicy.value, Baritone.settings().altoAutoEat.value,
                user.isActive(), user.isRunningIdleTask(), user.getCurrentTask() instanceof GamerTask,
                ExecutionControlCommands.isPaused(),
                player.isAlive() && !player.isDeadOrDying(),
                player.isCreative() || player.isSpectator(),
                mod.getWorld() != null && mod.getWorld().getDifficulty() == Difficulty.PEACEFUL,
                player.getFoodData().getFoodLevel(), only);
        long now = System.currentTimeMillis();
        if (shouldAsk(scene, _latch, now)) {
            RottenFleshPrompt.ask(open(now));
            return true;
        }
        return false;
    }

    public enum Answer { NONE_OPEN, STALE, TAKEN }

    // with an id (a button) only the open question counts. typed without one it is just the setting, open question or
    // not, and closes whatever was up
    public Answer take(Long id) {
        if (id == null) {
            _openId = 0;
            return Answer.TAKEN;
        }
        if (_openId == 0) return Answer.NONE_OPEN;
        if (id != _openId) return Answer.STALE;
        _openId = 0;
        return Answer.TAKEN;
    }

    // saved the way #set saves, so the answer is there after a restart and a task's own setting overrides don't undo it
    public static void remember(boolean eat) {
        var setting = Baritone.settings().altoRottenFleshPolicy;
        setting.value = eat ? RottenFleshPolicy.YES : RottenFleshPolicy.NO;
        AltoClefBridge.userChanged(setting);
        AltoClefBridge.saveSettings(Baritone.settings());
    }

    long open(long now) {
        _latch.asked(now);
        _openId = _nextId++;
        return _openId;
    }

    Latch latch() {
        return _latch;
    }
}
