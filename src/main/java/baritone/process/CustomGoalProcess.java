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

package baritone.process;

import baritone.pathing.tungsten.CourseScout;
import baritone.pathing.tungsten.NeoSearches;
import baritone.behavior.FallFloor;
import baritone.behavior.RouteMemory;
import baritone.pathing.movement.movements.PendingTables;
import baritone.Baritone;
import baritone.api.pathing.goals.Goal;
import baritone.api.process.ICustomGoalProcess;
import baritone.api.process.PathingCommand;
import baritone.api.process.PathingCommandType;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import baritone.utils.BaritoneProcessHelper;
import baritone.utils.InputOverrideHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;

/**
 * As set by ExampleBaritoneControl or something idk
 *
 * @author leijurv
 */
public final class CustomGoalProcess extends BaritoneProcessHelper implements ICustomGoalProcess {

    /**
     * The current goal
     */
    private Goal goal;

    /**
     * The most recent goal. Not invalidated upon {@link #onLostControl()}
     */
    private Goal mostRecentGoal;

    /**
     * The current process state.
     *
     * @see State
     */
    private State state;

    public CustomGoalProcess(Baritone baritone) {
        super(baritone);
    }

    @Override
    public void setGoal(Goal goal) {
        if (!java.util.Objects.equals(goal, this.goal)) {
            FallFloor.markGoal();
            RouteMemory.newGoal(); // (somewhere to go: where we've been on the way to anywhere else isn't going back)
            this.stillSince = 0;
        }
        this.goal = goal;
        this.mostRecentGoal = goal;
        if (baritone.getElytraProcess().isActive()) {
            try {
                baritone.getElytraProcess().pathTo(goal);
            } catch (IllegalArgumentException e) {
                logDirect("Failed to update elytra goal because: " + e.getMessage(), ChatFormatting.RED);
            }
        }
        if (this.state == State.NONE) {
            this.state = State.GOAL_SET;
        }
        if (this.state == State.EXECUTING) {
            this.state = State.PATH_REQUESTED;
        }
    }

    @Override
    public void path() {
        this.state = State.PATH_REQUESTED;
    }

    @Override
    public Goal getGoal() {
        return this.goal;
    }

    @Override
    public Goal mostRecentGoal() {
        return this.mostRecentGoal;
    }

    @Override
    public boolean isActive() {
        return this.state != State.NONE;
    }

    // actually going somewhere. a bare #goal stays GOAL_SET forever while the player walks around by hand
    public boolean isPathingToGoal() {
        return this.state == State.PATH_REQUESTED || this.state == State.EXECUTING || this.state == State.WAITING_FOR_TABLES;
    }

    @Override
    public PathingCommand onTick(boolean calcFailed, boolean isSafeToCancel) {
        switch (this.state) {
            case GOAL_SET:
                return new PathingCommand(this.goal, PathingCommandType.CANCEL_AND_SET_GOAL);
            case WAITING_FOR_TABLES:
                holdLadder();
                if (airWaitTicks > 0) {
                    airWaitTicks--; // (see the mid air retry below: wait for where we land, tables or no tables)
                    return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
                }
                if (!PendingTables.waiting() || ++tableWaitTicks > TABLE_WAIT_TICKS) {
                    this.state = State.PATH_REQUESTED;
                } else if (PendingTables.finds() != tableFinds && tableWaitTicks >= FOUND_WAIT_TICKS) {
                    // one of the jumps being worked out has turned out to be a way: look again now. the rest of the queue
                    // (dozens of searches round here, most of them coming to nothing, seconds each) isn't what we're waiting
                    // for, and waiting for all of it was half a minute stood next to a jump that was ready
                    tableRetries = Math.max(0, tableRetries - 1); // (not one of the tries: it's the queue moving, not time passing)
                    this.state = State.PATH_REQUESTED;
                }
                return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
            case DROPPING: {
                net.minecraft.client.player.LocalPlayer p = ctx.player();
                Float yaw = p == null ? null : dropDirection();
                boolean gone = p == null || p.position().distanceToSqr(dropFrom) > 16 || p.getY() < dropFrom.y - 3;
                if (gone || yaw == null || ++dropTicks > DROP_TICKS) {
                    baritone.getInputOverrideHandler().setInputForceState(Input.MOVE_FORWARD, false);
                    this.state = State.PATH_REQUESTED;
                    return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
                }
                baritone.getLookBehavior().updateTarget(new Rotation(yaw, 30F), true);
                baritone.getInputOverrideHandler().setInputForceState(Input.MOVE_FORWARD, true);
                return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
            }
            case CENTRING: {
                net.minecraft.client.player.LocalPlayer p = ctx.player();
                InputOverrideHandler keys = baritone.getInputOverrideHandler();
                double cx = p == null ? 0 : Math.floor(p.getX()) + 0.5 - p.getX(), cz = p == null ? 0 : Math.floor(p.getZ()) + 0.5 - p.getZ();
                double off = Math.sqrt(cx * cx + cz * cz), speed = p == null ? 0 : p.getDeltaMovement().horizontalDistance();
                boolean there = off < 0.1 && speed < 0.03;
                if (p == null || !p.isInWater() || there || ++centreTicks > CENTRE_TICKS) {
                    keys.setInputForceState(Input.MOVE_FORWARD, false);
                    keys.setInputForceState(Input.JUMP, false);
                    this.state = State.PATH_REQUESTED;
                    return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
                }
                // (holding jump the whole time: let go in a lone water block and we sink out of the bottom of it)
                keys.setInputForceState(Input.JUMP, true);
                if (off > 0.1 && !(off < 0.3 && speed > 0.06)) {
                    baritone.getLookBehavior().updateTarget(new Rotation((float) Math.toDegrees(Math.atan2(cz, cx)) - 90F, 0F), true);
                    keys.setInputForceState(Input.MOVE_FORWARD, true);
                } else {
                    keys.setInputForceState(Input.MOVE_FORWARD, false);
                }
                return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
            }
            case PATH_REQUESTED:
                holdLadder(); // (and while the search runs: the executor takes the keys over when there's a path)
                // return FORCE_REVALIDATE_GOAL_AND_PATH just once
                tableMisses = PendingTables.misses();
                PathingCommand ret = new PathingCommand(this.goal, PathingCommandType.FORCE_REVALIDATE_GOAL_AND_PATH);
                this.state = State.EXECUTING;
                return ret;
            case EXECUTING:
                if (baritone.getPathingBehavior().getCurrent() == null) {
                    holdLadder();
                } else {
                    holdingLadder = false; // (the executor's keys now)
                }
                if (calcFailed && tableRetries < TABLE_RETRIES && PendingTables.misses() != tableMisses) {
                    // the first path of a session runs into shapes nobody has worked out yet (a neo, a ladder grab, a
                    // momentum jump): "don't know" for now, worked out in a second in the background. give it that second
                    // and ask again, instead of telling the user there's no path the first time and finding one the second
                    tableRetries++;
                    tableWaitTicks = 0;
                    tableFinds = PendingTables.finds();
                    logDebug("Some of the jumps here are still being worked out, trying again in a moment");
                    this.state = State.WAITING_FOR_TABLES;
                    return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
                }
                if (calcFailed && waterRetries < WATER_RETRIES && ctx.player() != null && ctx.player().isInWater()) {
                    // floating in water with nothing found from here: over to the middle of the block (where the jumps out of
                    // it are worked out from, and where the rest of the water is all round), treading water, and ask again.
                    // never just stop: it's somewhere a player would swim about a bit and look again
                    waterRetries++;
                    centreTicks = 0;
                    if (waterRetries == 1) {
                        logDebug("No way on from the edge of the water, moving to the middle of it and looking again");
                    }
                    this.state = State.CENTRING;
                    return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
                }
                if (calcFailed && airRetries < AIR_RETRIES && ctx.player() != null && !ctx.player().onGround()
                        && !ctx.player().onClimbable() && !ctx.player().isInWater()) {
                    // planned from mid air (falling off a jump): nowhere to stand yet, so of course nothing. a parkour server
                    // puts us back on a checkpoint in a moment; ask again from wherever we end up
                    airRetries++;
                    airWaitTicks = AIR_WAIT_TICKS;
                    tableWaitTicks = TABLE_WAIT_TICKS;
                    this.state = State.WAITING_FOR_TABLES;
                    return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
                }
                if (calcFailed && (groundRetries < Baritone.settings().noPathRetries.value || stillWorking())) {
                    // nothing from here, this time: stood still a moment, ask again (Settings.noPathRetries)
                    groundRetries++;
                    RouteMemory.failedFrom(ctx.playerFeet());
                    logDebug("No way on from here yet, looking again (" + groundRetries + " of " + Baritone.settings().noPathRetries.value + ")");
                    airWaitTicks = GROUND_WAIT_TICKS;
                    tableWaitTicks = TABLE_WAIT_TICKS;
                    this.state = State.WAITING_FOR_TABLES;
                    return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
                }
                if ((calcFailed || noProgress()) && dropRetries < DROP_RETRIES && dropDirection() != null) {
                    // stuck somewhere there's no way on from (the top of a ladder, a block the last jump came down short
                    // of) on a parkour course: step off, the way a player would, and get put back on the last checkpoint
                    dropRetries++;
                    groundRetries = 0;
                    dropTicks = 0;
                    dropFrom = ctx.player().position();
                    stillSince = 0;
                    logDirect("No way on from here: stepping off to be put back on the course (" + dropRetries + " of " + DROP_RETRIES + ")");
                    FallFloor.steppedOff();
                    RouteMemory.deadEnd(ctx.playerFeet());
                    this.state = State.DROPPING;
                    return new PathingCommand(this.goal, PathingCommandType.REQUEST_PAUSE);
                }
                if (calcFailed) {
                    tableRetries = 0;
                    airRetries = 0;
                    groundRetries = 0;
                    dropRetries = 0;
                    // a user trip keeps its own copy of the goal, so dropping it here is fine. see TripBehavior
                    baritone.getTripBehavior().onCalcFailed(this.goal);
                    onLostControl();
                    return new PathingCommand(this.goal, PathingCommandType.CANCEL_AND_SET_GOAL);
                }
                if (baritone.getPathingBehavior().getCurrent() != null) {
                    workingSince = 0;
                    airRetries = 0; // (a plan came through: the retries start over)
                    groundRetries = 0;
                    waterRetries = 0;
                    if (baritone.getPathingBehavior().getCurrent().getPosition() > 2) {
                        dropRetries = 0; // (and it's getting somewhere)
                    }
                }
                if (this.goal == null || (this.goal.isInGoal(ctx.playerFeet()) && this.goal.isInGoal(baritone.getPathingBehavior().pathStart()))) {
                    baritone.getTripBehavior().onArrived(this.goal);
                    RouteMemory.save(); // the way here, kept now (see RouteMemory)
                    onLostControl(); // we're there xd
                    if (Baritone.settings().disconnectOnArrival.value) {
                        if (ctx.world() instanceof ClientLevel clientLevel) {
                            clientLevel.disconnect(Component.literal("[Baritone] Arrived at goal!"));
                        }
                    }
                    if (Baritone.settings().notificationOnPathComplete.value) {
                        logNotification("Pathing complete", false);
                    }
                    return new PathingCommand(this.goal, PathingCommandType.CANCEL_AND_SET_GOAL);
                }
                return new PathingCommand(this.goal, PathingCommandType.SET_GOAL_AND_PATH);
            default:
                throw new IllegalStateException("Unexpected state " + this.state);
        }
    }

    private static final int TABLE_RETRIES = 8, TABLE_WAIT_TICKS = 600, AIR_RETRIES = 20, AIR_WAIT_TICKS = 20, GROUND_WAIT_TICKS = 40;
    // how many times a goal may step off to be put back, and how long one goes on for
    private static final int DROP_RETRIES = 3, DROP_TICKS = 60;
    // in water with no path: how many times it swims to the middle and looks again before the usual giving up, and how long
    // it gives the swim
    private static final int WATER_RETRIES = 30, CENTRE_TICKS = 40;
    private int waterRetries, centreTicks;
    private int tableRetries, tableWaitTicks, airRetries, airWaitTicks, groundRetries, dropRetries, dropTicks;
    private net.minecraft.world.phys.Vec3 dropFrom = net.minecraft.world.phys.Vec3.ZERO;
    // waiting (for a jump to be worked out, to try again) while hanging on a ladder or a vine: sneak, which is what holds
    // a player on one. with nothing pressed a ladder is a slow fall, three blocks a second and out of the bottom of it:
    // Dam's first ladder, caught and climbed, and gone from under us in the two seconds the next jump took to work out
    private boolean holdingLadder;

    private void holdLadder() {
        net.minecraft.client.player.LocalPlayer p = ctx.player();
        boolean on = p != null && p.onClimbable() && !p.onGround();
        if (on || holdingLadder) {
            baritone.getInputOverrideHandler().setInputForceState(Input.SNEAK, on);
            holdingLadder = on;
        }
    }

    private long tableMisses, tableFinds;
    // at least this long between two looks, however fast the answers come in
    private static final int FOUND_WAIT_TICKS = 10;

    // which way to walk to step off into a drop, on a course that puts you back when you fall (FallFloor learned something
    // round here, or there's a remembered trail): the nearest side with nothing under it for a few blocks. null for none, or
    // not on such a course
    // a minute round the same spot (in eight blocks) without getting any nearer the goal, standing: paths that go a few blocks
    // and back (Chess (harder)'s snow under the tower, above where a fall puts you back) keep the no-path count from ever
    // getting to the step off
    private static final long NO_PROGRESS_MS = 60_000;
    private long stillSince;
    private double bestH = Double.MAX_VALUE;
    private net.minecraft.world.phys.Vec3 stillAt = net.minecraft.world.phys.Vec3.ZERO;

    // jumps from round where we stand are still being worked out in the background, and haven't been for longer than this:
    // not out of looks yet, whatever the count says. (ten looks are twenty seconds, a ledge chain can take longer than that
    // on its own, and with the step off next the bot walked off the top of Dam's ladder twice while the chain on from it
    // was a few seconds from done. what a player saw was a bot that wouldn't try the jump and jumped off instead)
    private static final long STILL_WORKING_MS = 150_000, STEP_OFF_AFTER_MS = 60_000, FOUND_GRACE_MS = 6_000;
    private long workingSince;
    private net.minecraft.world.phys.Vec3 workingAt = net.minecraft.world.phys.Vec3.ZERO;

    private boolean stillWorking() {
        if (ctx.player() == null || ctx.world() == null) {
            return false;
        }
        long now = ctx.world().getGameTime() * 50;
        if (workingSince == 0 || ctx.player().position().distanceToSqr(workingAt) > 9) {
            workingSince = now;
            workingAt = ctx.player().position();
        }
        var f = ctx.playerFeet();
        long waited = now - workingSince;
        // (a minute at the spot whatever's queued: the jump on from the top of Dam's ladder took the searches 36 seconds to
        // get round to, the looks were used up in five by the path planned ahead failing, and nothing was waiting within
        // eight blocks at that moment)
        // (and after any search near came back with a plan: the next look is the first that can use it)
        return waited < STEP_OFF_AFTER_MS || waited < STILL_WORKING_MS && NeoSearches.pendingNear(f.x, f.y, f.z, 8.0)
                || NeoSearches.foundNear(f.x, f.y, f.z, 8.0, FOUND_GRACE_MS);
    }

    private boolean noProgress() {
        net.minecraft.client.player.LocalPlayer p = ctx.player();
        if (p == null || this.goal == null) {
            return false;
        }
        // (game time: a minute of the game, however fast or slow it runs)
        long now = ctx.world() == null ? 0 : ctx.world().getGameTime() * 50;
        double h = this.goal.heuristic(ctx.playerFeet());
        if (stillSince == 0 || CourseScout.working() || p.position().distanceToSqr(stillAt) > 64) {
            // (somewhere else now: a jump on, a put back)
            stillSince = now;
            stillAt = p.position();
            bestH = h;
            return false;
        }
        if (h < bestH - 1) {
            bestH = h;
            stillSince = now;
            return false;
        }
        return p.onGround() && now - stillSince > NO_PROGRESS_MS;
    }

    private Float dropDirection() {
        net.minecraft.client.player.LocalPlayer p = ctx.player();
        if (p == null || !Baritone.settings().learnFallFloor.value || !FallFloor.parkourHere(p.getX(), p.getZ())) {
            return null;
        }
        net.minecraft.core.BlockPos feet = p.blockPosition();
        for (int r = 1; r <= 2; r++) {
            for (int d = 0; d < 8; d++) {
                int dx = new int[]{1, -1, 0, 0, 1, 1, -1, -1}[d] * r, dz = new int[]{0, 0, 1, -1, 1, -1, 1, -1}[d] * r;
                boolean open = true;
                for (int dy = -1; dy >= -3 && open; dy--) {
                    open = ctx.world().getBlockState(feet.offset(dx, dy, dz)).getCollisionShape(ctx.world(), feet.offset(dx, dy, dz)).isEmpty();
                }
                for (int dy = 0; dy <= 1 && open; dy++) {
                    open = ctx.world().getBlockState(feet.offset(dx, dy, dz)).getCollisionShape(ctx.world(), feet.offset(dx, dy, dz)).isEmpty();
                }
                if (open) {
                    double wx = feet.getX() + dx + 0.5 - p.getX(), wz = feet.getZ() + dz + 0.5 - p.getZ();
                    return net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(wz, wx)) - 90F);
                }
            }
        }
        // no drop near enough: on the edge of something that puts you back (the dam's glass floor, the middle of us still
        // over the gap, so it hasn't): onto the middle of it, and that puts us back
        for (double ox : new double[]{-0.29, 0.29}) {
            for (double oz : new double[]{-0.29, 0.29}) {
                int bx = net.minecraft.util.Mth.floor(p.getX() + ox), bz = net.minecraft.util.Mth.floor(p.getZ() + oz);
                net.minecraft.core.BlockPos under = new net.minecraft.core.BlockPos(bx, feet.getY() - 1, bz);
                if (FallFloor.deadly(ctx.world().getBlockState(under).getBlock(), bx, feet.getY(), bz)) {
                    double wx = bx + 0.5 - p.getX(), wz = bz + 0.5 - p.getZ();
                    return net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(wz, wx)) - 90F);
                }
            }
        }
        return null;
    }

    @Override
    public void onLostControl() {
        workingSince = 0;
        this.stillSince = 0;
        this.bestH = Double.MAX_VALUE;
        this.tableRetries = 0;
        this.airRetries = 0;
        this.groundRetries = 0;
        this.dropRetries = 0;
        this.waterRetries = 0;
        if (holdingLadder) {
            baritone.getInputOverrideHandler().setInputForceState(Input.SNEAK, false);
            holdingLadder = false;
        }
        if (this.state == State.DROPPING || this.state == State.CENTRING) {
            baritone.getInputOverrideHandler().setInputForceState(Input.MOVE_FORWARD, false);
        }
        if (this.state == State.CENTRING) {
            baritone.getInputOverrideHandler().setInputForceState(Input.JUMP, false);
        }
        this.state = State.NONE;
        this.goal = null;
    }

    @Override
    public String displayName0() {
        return "Custom Goal " + this.goal;
    }

    protected enum State {
        NONE,
        GOAL_SET,
        PATH_REQUESTED,
        EXECUTING,
        // a search came back empty after the neo / momentum / climb tables told it "don't know yet": waiting for them
        WAITING_FOR_TABLES,
        // stepping off the course to be put back on it (dropDirection)
        DROPPING,
        // floating in water with no way on found: over to the middle of the block and look again
        CENTRING
    }
}
