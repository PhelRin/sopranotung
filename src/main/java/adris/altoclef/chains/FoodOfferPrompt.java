package adris.altoclef.chains;

import baritone.api.utils.Helper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import static baritone.api.command.IBaritoneChatControl.FORCE_COMMAND_PREFIX;

// the chat line FoodOffer asks with. every chat component of it lives here, same shape as NetherPrompt
public final class FoodOfferPrompt {

    // the command the buttons run, and what the player can type instead. HungryCommand answers it
    public static final String COMMAND = "hungry";
    public static final String QUESTION = "Soprano noticed you're a bit hungry with no food, would you like me to get food for you?";

    private FoodOfferPrompt() {
    }

    public static void ask(long id) {
        MutableComponent msg = Component.literal(QUESTION + " ");
        msg.append(button("[Yes]", ChatFormatting.GREEN, COMMAND + " yes " + id, "Get some food, then carry on with the task"));
        msg.append(Component.literal(" "));
        msg.append(button("[No]", ChatFormatting.RED, COMMAND + " no " + id, "Leave it, keep going without food"));
        Helper.HELPER.logDirect(false, msg);
    }

    static MutableComponent button(String text, ChatFormatting color, String command, String hover) {
        MutableComponent c = Component.literal(text);
        c.setStyle(c.getStyle()
            .withColor(color)
            .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover)))
            .withClickEvent(new ClickEvent.RunCommand(FORCE_COMMAND_PREFIX + command)));
        return c;
    }
}
