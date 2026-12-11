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

package baritone.api.utils;

/**
 * Whether AltoClef eats rotten flesh when it is the only food left, see {@code Settings#altoRottenFleshPolicy}.
 */
public enum RottenFleshPolicy {
    /**
     * Not answered yet: ask in chat the first time it comes up, and only eat it when nearly starving until then.
     */
    ASK,
    /**
     * Eat it whenever the bot would normally eat and there is nothing better.
     */
    YES,
    /**
     * Never eat it, not even when starving.
     */
    NO
}
