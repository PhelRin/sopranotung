/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.pathing.tungsten;

import baritone.api.pathing.goals.Goal;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.CalculationContext;

// what the scout thinks of the look of a step, for ScoutDebug
public class SceneryLookPeek {
    private final SceneryLook look;

    public SceneryLookPeek(CalculationContext context, BetterBlockPos start, Goal goal) {
        look = new SceneryLook(context, start, goal);
    }

    public String say(CourseScout.Step s) {
        SceneryLook.Piece p = look.under(s.to().x, s.to().y, s.to().z);
        return "[" + Math.round(look.price(s.from().x, s.from().y, s.from().z, s.to().x, s.to().y, s.to().z)) + " " + (p == null ? "-" : p.block.getDescriptionId().replace("block.minecraft.", "") + "/" + p.size) + "]";
    }
}
