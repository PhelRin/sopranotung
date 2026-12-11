package adris.altoclef.commands;

import adris.altoclef.AltoClef;
import adris.altoclef.chains.FoodChain;
import adris.altoclef.chains.FoodOffer;
import adris.altoclef.chains.RottenFleshOffer;
import adris.altoclef.chains.RottenFleshPrompt;
import adris.altoclef.chains.UserTaskChain;
import adris.altoclef.tasks.resources.CollectFoodTask;
import adris.altoclef.tasks.speedrun.gamer.GamerTask;
import baritone.api.IBaritone;
import baritone.api.command.argument.IArgConsumer;
import baritone.api.command.exception.CommandException;
import baritone.api.command.exception.CommandInvalidStateException;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

// the answer to "you're hungry with no food, shall I get some?" (FoodOffer). the [Yes] and [No] in chat run this with the
// question's id on the end, so a click on an old question can't answer a new one. typed without an id it answers the open one
public class HungryCommand extends AltoClefCommand {

    public HungryCommand(IBaritone baritone) {
        super(baritone, "hungry");
    }

    @Override
    protected void run(AltoClef mod, String label, IArgConsumer args) throws CommandException {
        args.requireMin(1);
        if (args.peekString().equalsIgnoreCase(RottenFleshPrompt.SUBCOMMAND)) {
            args.getString();
            runRotten(mod, args);
            return;
        }
        args.requireMax(2);
        boolean yes = yesOrNo(args);
        Long id = questionId(args);
        UserTaskChain user = mod.getUserTaskChain();
        // #gamer looks after its own food, nothing here may touch it
        if (user.getCurrentTask() instanceof GamerTask) {
            mod.log("#gamer gets its own food, nothing to answer.");
            done();
            return;
        }
        switch (mod.getFoodOffer().take(id)) {
            case NONE_OPEN -> {
                mod.log("I'm not asking about food right now.");
                done();
                return;
            }
            case STALE -> {
                mod.log("That was an older question, answer the latest one.");
                done();
                return;
            }
            case TAKEN -> {
            }
        }
        if (!yes) {
            mod.log("Okay, I won't get food.");
            done();
            return;
        }
        if (user.isActive() && !user.isRunningIdleTask()) {
            // a new user task would replace the one running. the food chain outranks it instead and hands it back after
            mod.getFoodChain().requestCollect(FoodOffer.UNITS);
            mod.log("Okay, getting some food first, then back to the task.");
            done();
            return;
        }
        // nothing to come back to: same as #food 30, plus the food in the bag CollectFoodTask counts but nobody eats
        var bag = mod.getItemStorage().getItemStacksPlayerInventory(true);
        startTask(mod, new CollectFoodTask(FoodChain.requestTarget(FoodOffer.UNITS, FoodOffer.fullScore(bag),
                FoodOffer.eatableScore(bag, FoodOffer.rottenIsFood()))));
    }

    // hungry rotten yes|no [id]: the answer to RottenFleshOffer's question, saved as altoRottenFleshPolicy. it never
    // touches #gamer (that keeps its own rule whatever this says), so unlike the food answer it works during one too
    private void runRotten(AltoClef mod, IArgConsumer args) throws CommandException {
        args.requireMin(1);
        args.requireMax(2);
        boolean yes = yesOrNo(args);
        Long id = questionId(args);
        switch (mod.getRottenFleshOffer().take(id)) {
            case NONE_OPEN -> {
                mod.log("I'm not asking about rotten flesh right now. You can change it in settings.");
                done();
                return;
            }
            case STALE -> {
                mod.log("That was an older question, answer the latest one.");
                done();
                return;
            }
            case TAKEN -> {
            }
        }
        RottenFleshOffer.remember(yes);
        mod.log(yes ? RottenFleshOffer.YES_REPLY : RottenFleshOffer.NO_REPLY);
        done();
    }

    private static boolean yesOrNo(IArgConsumer args) throws CommandException {
        String word = args.getString().toLowerCase(Locale.ROOT);
        if (word.equals("yes") || word.equals("y")) return true;
        if (word.equals("no") || word.equals("n")) return false;
        throw new CommandInvalidStateException("yes or no");
    }

    private static Long questionId(IArgConsumer args) throws CommandException {
        if (!args.hasAny()) return null;
        try {
            return Long.parseLong(args.getString());
        } catch (NumberFormatException e) {
            throw new CommandInvalidStateException("that's not a question id");
        }
    }

    @Override
    public Stream<String> tabComplete(String label, IArgConsumer args) throws CommandException {
        if (args.hasExactlyOne()) {
            String typed = args.peekString().toLowerCase(Locale.ROOT);
            return Stream.of("yes", "no", RottenFleshPrompt.SUBCOMMAND).filter(s -> s.startsWith(typed));
        }
        if (args.has(2) && !args.has(3) && args.peekString().equalsIgnoreCase(RottenFleshPrompt.SUBCOMMAND)) {
            args.getString();
            String typed = args.peekString().toLowerCase(Locale.ROOT);
            return Stream.of("yes", "no").filter(s -> s.startsWith(typed));
        }
        return Stream.empty();
    }

    @Override
    public String getShortDesc() {
        return "Answer the get-food or rotten flesh question";
    }

    @Override
    public List<String> getLongDesc() {
        return Arrays.asList(
                "While a task runs (not #gamer) and you are hungry with no food left, Soprano asks in chat if it",
                "should get food for you (see the altoOfferFoodWhenHungry setting). Click [Yes] or [No] there,",
                "or answer with this command.",
                "",
                "Usage:",
                "> hungry yes - Get some food, then carry on with the task",
                "> hungry no - Leave it",
                "",
                "When rotten flesh is the only food you have it asks once whether to eat it, and saves the answer",
                "(the altoRottenFleshPolicy setting, which you can change later).",
                "> hungry rotten yes - Eat rotten flesh when hungry and there is nothing better",
                "> hungry rotten no - Never eat rotten flesh"
        );
    }
}
