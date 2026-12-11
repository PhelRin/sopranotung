package adris.altoclef.chains;

import baritone.api.utils.Helper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

// the chat line RottenFleshOffer asks with, same buttons as FoodOfferPrompt. HungryCommand's "rotten" answers it
public final class RottenFleshPrompt {

    public static final String QUESTION = "Soprano is noticing you're getting hungry but the only food you have in your inventory is rotten flesh. Do you want Soprano to eat rotten flesh or no?";
    // after the command word: hungry rotten yes|no <id>
    public static final String SUBCOMMAND = "rotten";

    private RottenFleshPrompt() {
    }

    public static void ask(long id) {
        String command = FoodOfferPrompt.COMMAND + " " + SUBCOMMAND;
        MutableComponent msg = Component.literal(QUESTION + " ");
        msg.append(FoodOfferPrompt.button("[Yes]", ChatFormatting.GREEN, command + " yes " + id,
                "Eat rotten flesh when hungry and there is nothing better. Saved, you can change it in settings"));
        msg.append(Component.literal(" "));
        msg.append(FoodOfferPrompt.button("[No]", ChatFormatting.RED, command + " no " + id,
                "Never eat rotten flesh. Saved, you can change it in settings"));
        Helper.HELPER.logDirect(false, msg);
    }
}
