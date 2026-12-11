package adris.altoclef.commands;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.misc.EquipArmorTask;
import adris.altoclef.ui.HudText;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.StorageHelper;
import baritone.api.IBaritone;
import baritone.api.command.argument.IArgConsumer;
import baritone.api.command.exception.CommandException;
import baritone.api.command.exception.CommandInvalidStateException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.apache.commons.lang3.ArrayUtils;

public class EquipCommand extends AltoClefCommand {

    public EquipCommand(IBaritone baritone) {
        super(baritone, "equip");
    }

    // the one word shortcuts for a full set, null for anything else
    private static ItemTarget[] armorSet(String word) {
        Item[] pieces = switch (word.toLowerCase()) {
            case "leather" -> new Item[]{Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS};
            case "iron" -> new Item[]{Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};
            case "gold" -> new Item[]{Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS};
            case "diamond" -> new Item[]{Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
            case "netherite" -> new Item[]{Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};
            default -> null;
        };
        if (pieces == null) {
            return null;
        }
        return Arrays.stream(pieces).map(ItemTarget::new).toArray(ItemTarget[]::new);
    }

    @Override
    protected void run(AltoClef mod, String label, IArgConsumer args) throws CommandException {
        args.requireMin(1);
        // a lone "iron" is the whole set, anything longer is a list of pieces
        ItemTarget[] set = args.hasExactlyOne() ? armorSet(args.peekString()) : null;
        if (set != null) {
            args.get();
            startTask(mod, new EquipArmorTask(set).billed());
            return;
        }
        List<ItemArgs.Entry> entries = parseEntries(args, AltoItem.EQUIP);
        List<String> names = entries.stream().map(ItemArgs.Entry::name).toList();
        String mix = mixProblem(names);
        if (mix != null) {
            throw new CommandInvalidStateException(mix);
        }
        if (names.size() == 1 && !worn(names.get(0))) {
            hold(mod, names.get(0));
            done();
            return;
        }
        for (String n : names) {
            uncatalogued(mod, n);
        }
        ItemTarget[] items = entries.stream().map(e -> AltoItem.EQUIP.target(e.name(), e.count())).toArray(ItemTarget[]::new);
        startTask(mod, new EquipArmorTask(items).billed());
    }

    // copper, chainmail and turtle armor have no catalogue entry, so a missing one would have EquipArmorTask asking for a
    // task that doesn't exist and showing "Putting on" forever. fine to wear one we have, no use asking for one we don't
    private static void uncatalogued(AltoClef mod, String name) throws CommandException {
        if (AltoItem.CATALOGUE.accepts(name)) {
            return;
        }
        Item[] matches = AltoItem.EQUIP.target(name, 1).getMatches();
        if (!mod.getItemStorage().hasItem(matches) && !StorageHelper.isArmorEquipped(mod, matches)) {
            throw new CommandInvalidStateException("you don't have " + name + ", and Soprano can't get that one for you");
        }
    }

    // armor and a shield get put on (the shield in the offhand, EquipArmorTask knows that one), the rest goes in the hand
    static boolean worn(String name) {
        Item[] matches = AltoItem.EQUIP.target(name, 1).getMatches();
        return matches.length > 0 && Arrays.stream(matches).allMatch(i -> i == Items.SHIELD || ItemHelper.isArmor(i));
    }

    // null when the names make one equip: any number of things to wear, or one thing on its own for the hand. two hands
    // full is a thing we can't do, and a sword riding along with armor would quietly get gathered like a piece
    static String mixProblem(List<String> names) {
        if (names.size() < 2) {
            return null;
        }
        for (String n : names) {
            if (!worn(n)) {
                return n + " goes in your hand, equip one item to hold at a time: " + GameChecks.prefix() + "equip " + n;
            }
        }
        return null;
    }

    // straight into the hand, no task. only what we already have: fetching a sword is what get is for
    private static void hold(AltoClef mod, String name) throws CommandException {
        Item[] matches = AltoItem.EQUIP.target(name, 1).getMatches();
        // ask first, the one item forceEquipItem moves the selected slot even when there is nothing to put in it
        if (!mod.getItemStorage().hasItem(matches)) {
            throw new CommandInvalidStateException("you don't have " + name + (AltoItem.CATALOGUE.accepts(name)
                    ? ", " + AltoClefCommands.prefix() + "get " + name + " first" : ""));
        }
        Inventory inv = mod.getPlayer().getInventory();
        // already on the hotbar: just pick that slot, so nobody's hotbar gets rearranged for a sword they put there themselves
        for (int i = 0; i < 9; i++) {
            if (ArrayUtils.contains(matches, inv.getNonEquipmentItems().get(i).getItem())) {
                inv.setSelectedSlot(i);
                mod.log("Holding " + HudText.item(inv.getNonEquipmentItems().get(i).getItem()));
                return;
            }
        }
        if (!mod.getSlotHandler().forceEquipItem(matches, true)) {
            throw new CommandInvalidStateException("couldn't get " + name + " into your hand, try again in a moment");
        }
        mod.log("Holding " + HudText.item(mod.getPlayer().getMainHandItem().getItem()));
    }

    @Override
    public Stream<String> tabComplete(String label, IArgConsumer args) throws CommandException {
        return args.tabCompleteDatatype(AltoItem.EQUIP);
    }

    @Override
    public String getShortDesc() {
        return "Put on armor or a shield, or hold an item";
    }

    @Override
    public List<String> getLongDesc() {
        return Arrays.asList(
                "The equip command has Soprano put on armor and a shield, getting any it does not have yet, or puts one item you already have in your hand.",
                "",
                "A single set name (leather, iron, gold, diamond, netherite) means all four pieces of that set. Armor pieces and a shield can be listed together, with an optional count each; the shield goes in the off hand. Anything else (a sword, a pickaxe, food) is held in your main hand, one item at a time, and has to be in your inventory already.",
                "",
                "Usage:",
                "> equip <set> - Equip a whole armor set.",
                "> equip <piece> [count] <piece> [count] ... - Equip these armor pieces and/or a shield.",
                "> equip <item> - Hold this item in your main hand.",
                "",
                "Examples:",
                "> equip diamond",
                "> equip iron_helmet iron_boots shield",
                "> equip diamond_sword"
        );
    }
}
