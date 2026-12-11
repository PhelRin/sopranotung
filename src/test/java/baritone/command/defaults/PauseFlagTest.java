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

package baritone.command.defaults;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.ItemFixture;
import baritone.api.IBaritone;
import baritone.api.command.Command;
import baritone.command.argument.ArgConsumer;
import baritone.command.argument.CommandArguments;
import java.lang.reflect.Proxy;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

// isPaused is what altoclef reads to leave the player's menus alone, so it has to follow pause, resume and stop
public class PauseFlagTest {

    private ExecutionControlCommands commands;

    @BeforeClass
    public static void bootstrap() {
        ItemFixture.boot();
    }

    @After
    public void unpause() {
        if (ExecutionControlCommands.isPaused()) {
            run(commands.resumeCommand, "resume");
        }
    }

    // the flag flips before the chat line, and chat needs a running game. so the line throws here and that's fine
    private static void run(Command c, String label) {
        try {
            c.execute(label, new ArgConsumer(null, CommandArguments.from("")));
        } catch (Throwable ignored) {
        }
    }

    @Test
    public void followsPauseResumeAndStop() {
        commands = new ExecutionControlCommands(fakeBaritone());
        assertFalse(ExecutionControlCommands.isPaused());
        run(commands.pauseCommand, "pause");
        assertTrue(ExecutionControlCommands.isPaused());
        run(commands.resumeCommand, "resume");
        assertFalse(ExecutionControlCommands.isPaused());
        run(commands.pauseCommand, "pause");
        run(commands.cancelCommand, "stop");
        assertFalse(ExecutionControlCommands.isPaused());
    }

    // same trick as SetCommandRenameTest: an IBaritone that hands out more of itself, enough to build the commands
    private static IBaritone fakeBaritone() {
        return (IBaritone) fake(IBaritone.class);
    }

    private static Object fake(Class<?> type) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            if (method.getName().equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            if (method.getName().equals("equals")) {
                return proxy == args[0];
            }
            if (r.isInterface()) {
                return fake(r);
            }
            if (r == boolean.class) {
                return false;
            }
            if (r.isPrimitive() && r != void.class) {
                return r == double.class ? 0.0 : r == float.class ? 0f : r == long.class ? 0L : r == int.class ? 0 : r == short.class ? (short) 0 : r == byte.class ? (byte) 0 : '\0';
            }
            return null;
        });
    }
}
