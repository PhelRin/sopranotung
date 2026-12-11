/*
 * This file is part of Soprano.
 *
 * Soprano is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Soprano is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Soprano.  If not, see <https://www.gnu.org/licenses/>.
 */

package adris.altoclef.commands;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.ItemFixture;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

public class EquipCommandTest {
    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    private static String routine(String line) {
        return RoutineLines.problem(new RoutineStep(RoutineStep.Kind.EQUIP, line), GameChecks.INSTANCE);
    }

    @Test
    public void equipTakesMoreThanArmor() {
        // the report: "diamond_sword is not armor Soprano knows about"
        assertTrue(AltoItem.EQUIP.accepts("diamond_sword"));
        assertTrue(AltoItem.EQUIP.accepts("shield"));
        assertTrue(AltoItem.EQUIP.accepts("iron_helmet"));
        assertTrue(AltoItem.EQUIP.accepts("torch"));
        assertFalse(AltoItem.EQUIP.accepts("not_a_real_thing"));
        assertTrue(AltoItem.EQUIP.names().contains("diamond_sword"));
    }

    @Test
    public void armorAndShieldAreWornTheRestIsHeld() {
        assertTrue(EquipCommand.worn("diamond_helmet"));
        assertTrue(EquipCommand.worn("netherite_boots"));
        assertTrue(EquipCommand.worn("shield"));
        assertFalse(EquipCommand.worn("diamond_sword"));
        assertFalse(EquipCommand.worn("iron_pickaxe"));
        assertFalse(EquipCommand.worn("torch"));
    }

    @Test
    public void oneThingToHoldAtATime() {
        assertNull(EquipCommand.mixProblem(List.of("diamond_sword")));
        assertNull(EquipCommand.mixProblem(List.of("shield")));
        assertNull(EquipCommand.mixProblem(List.of("iron_helmet", "iron_boots", "shield")));
        String mixed = EquipCommand.mixProblem(List.of("iron_helmet", "diamond_sword"));
        assertNotNull(mixed);
        assertTrue(mixed, mixed.contains("diamond_sword"));
        assertNotNull(EquipCommand.mixProblem(List.of("diamond_sword", "iron_sword")));
    }

    @Test
    public void routineEquipStepsTakeTheSameThings() {
        assertNull(routine("equip diamond"));
        assertNull(routine("equip diamond_helmet diamond_boots"));
        assertNull(routine("equip diamond_sword"));
        assertNull(routine("equip shield"));
        assertNull(routine("equip iron_chestplate shield"));
        assertNotNull(routine("equip diamond_sword iron_helmet"));
        assertNotNull(routine("equip not_a_real_thing"));
    }
}
