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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

// the stable-only #gamer warning: which builds get it and that a start prints it exactly once
public class GamerNoticeTest {

    @Test
    public void stablesGetTheNotice() {
        assertTrue(GamerCommand.showsExperimentalNotice("1.1.7"));
        assertTrue(GamerCommand.showsExperimentalNotice("1.1.7-anyversion"));
    }

    @Test
    public void nightliesDont() {
        assertFalse(GamerCommand.showsExperimentalNotice("1.1.7-nightly.19"));
        assertFalse(GamerCommand.showsExperimentalNotice("1.1.7-nightly.19-anyversion"));
    }

    @Test
    public void aDevBuildCountsAsStable() {
        // no -Prelease_version: the jar says whatever mod_version is, the updater files that under stable too
        assertTrue(GamerCommand.showsExperimentalNotice("1.1.6"));
        // ci and a broken expand give something that isn't a version at all, those still get warned
        assertTrue(GamerCommand.showsExperimentalNotice("oprano-v1.1.7-nightly.18-4-g33af63dd9"));
        assertTrue(GamerCommand.showsExperimentalNotice("unknown"));
    }

    @Test
    public void aStartPrintsTheNoticeOnce() {
        List<String> chat = new ArrayList<>();
        GamerCommand.experimentalNotice(chat::add, "1.1.7");
        assertEquals(GamerCommand.EXPERIMENTAL_NOTICE, chat);
        assertTrue(chat.get(0).contains("experimental"));
    }

    @Test
    public void aNightlyStartPrintsNothing() {
        List<String> chat = new ArrayList<>();
        GamerCommand.experimentalNotice(chat::add, "1.1.7-nightly.19");
        assertTrue(chat.isEmpty());
    }
}
