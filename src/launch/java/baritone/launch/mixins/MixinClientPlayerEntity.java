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

package baritone.launch.mixins;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.event.events.PlayerUpdateEvent;
import baritone.api.event.events.SprintStateEvent;
import baritone.api.event.events.type.EventState;
import baritone.behavior.LookBehavior;
import baritone.utils.InputOverrideHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * @author Brady
 * @since 8/1/2018
 */
@Mixin(LocalPlayer.class)
public class MixinClientPlayerEntity {
    @Unique
    private static final MethodHandle MAY_FLY = baritone$resolveMayFly();

    @Unique
    private static MethodHandle baritone$resolveMayFly() {
        try {
            var lookup = MethodHandles.publicLookup();
            return lookup.findVirtual(LocalPlayer.class, "mayFly", MethodType.methodType(boolean.class));
        } catch (NoSuchMethodException e) {
            return null;
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "net/minecraft/client/player/AbstractClientPlayer.tick()V",
                    shift = At.Shift.AFTER
            )
    )
    private void onPreUpdate(CallbackInfo ci) {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer((LocalPlayer) (Object) this);
        if (baritone != null) {
            baritone.getGameEventHandler().onPlayerUpdate(new PlayerUpdateEvent(EventState.PRE));
        }
    }

    @Redirect(
            method = "aiStep",
            at = @At(
                    value = "FIELD",
                    target = "net/minecraft/world/entity/player/Abilities.mayfly:Z"
            )
    )
    @Group(name = "mayFly", min = 1, max = 1)
    private boolean isAllowFlying(Abilities capabilities) {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer((LocalPlayer) (Object) this);
        if (baritone == null) {
            return capabilities.mayfly;
        }
        return !baritone.getPathingBehavior().isPathing() && capabilities.mayfly;
    }

    @Redirect(
        method = "aiStep",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;mayFly()Z"
        )
    )
    @Group(name = "mayFly", min = 1, max = 1)
    private boolean onMayFlyNeoforge(LocalPlayer instance) throws Throwable {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer((LocalPlayer) (Object) this);
        if (baritone == null) {
            return (boolean) MAY_FLY.invokeExact(instance);
        }
        return !baritone.getPathingBehavior().isPathing() && (boolean) MAY_FLY.invokeExact(instance);
    }

    @Redirect(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Input;sprint()Z"
            )
    )
    private boolean redirectSprintInput(final Input instance) {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer((LocalPlayer) (Object) this);
        if (baritone == null) {
            return instance.sprint();
        }
        if (SPRINT_LOG) {
            LocalPlayer self = (LocalPlayer) (Object) this;
            SprintStateEvent probe = new SprintStateEvent();
            baritone.getGameEventHandler().onPlayerSprintState(probe);
            System.out.println("[sprint] key asked: event " + probe.getState() + ", sprinting " + self.isSprinting() + ", can start " + this.canStartSprinting()
                    + ", forward " + self.input.hasForwardImpulse() + " " + self.input.getMoveVector().y + ", keys " + self.input.keyPresses
                    + ", hit " + self.horizontalCollision + " minor " + self.minorHorizontalCollision + ", crouching " + self.isCrouching()
                    + ", at " + self.position());
        }
        // a crit hop in the air. checked before the event so nobody's opinion (a path, the toggle) can outvote it, the lock
        // only lives while the hop keeps asking for it
        if (((InputOverrideHandler) baritone.getInputOverrideHandler()).sprintLocked()) {
            return false;
        }
        SprintStateEvent event = new SprintStateEvent();
        baritone.getGameEventHandler().onPlayerSprintState(event);
        if (event.getState() != null) {
            return event.getState();
        }
        if (baritone != BaritoneAPI.getProvider().getPrimaryBaritone()) {
            // hitting control shouldn't make all bots sprint
            return false;
        }
        return instance.sprint();
    }

    // SOPRANO_SPRINT_LOG: what the sprint question was answered with every tick, into the log
    @Unique
    private static final boolean SPRINT_LOG = System.getenv("SOPRANO_SPRINT_LOG") != null;

    @Shadow
    protected int sprintTriggerTime;

    // a Tungsten jump being flown with the aim exact (exactAimInJumps) is played key for key off a sim of the player, and
    // the sim has no double tap: W let go and pressed again inside vanilla's sprint window starts a sprint nobody asked
    // for, a third more push than the plan has for as long as W stays down (the fine steps onto a takeoff spot are
    // exactly that, tap after tap). no window while one is flown
    @Inject(
            method = "aiStep",
            at = @At("HEAD"),
            require = 0
    )
    private void noDoubleTapSprint(CallbackInfo ci) {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer((LocalPlayer) (Object) this);
        if (baritone != null && ((LookBehavior) baritone.getLookBehavior()).exactYaw() != null) {
            this.sprintTriggerTime = 0;
        }
    }

    // and whether a brush against a wall is a graze that keeps the sprint (under 8 degrees off where the keys point) is
    // worked out from the yaw the keys really went by this tick (the jump's own, MixinEntity.moveRelativeHead), not the
    // camera's: with free look on the camera is wherever the user left it, and the same jump kept or lost its sprint on
    // the wall beside the takeoff depending on which way they happened to be looking
    @Redirect(
            method = "isHorizontalCollisionMinor",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;getYRot()F"
            ),
            require = 0
    )
    private float grazeYaw(LocalPlayer self) {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer(self);
        Float exact = baritone == null ? null : ((LookBehavior) baritone.getLookBehavior()).exactYaw();
        return exact != null ? exact : self.getYRot();
    }

    @Shadow
    private boolean canStartSprinting() {
        // mixin swaps this for the real one, it never runs
        throw new AssertionError();
    }

    // viafabricplus redirects the canStartSprinting() call in aiStep on old (<= 1.21.4) servers, runs
    // the old double tap logic and only listens to the real ctrl key, so redirectSprintInput never runs
    // and the bot walks everywhere. so we start the sprint ourselves before that block gets a say.
    // anchored on Tutorial.onInput instead of canStartSprinting because a redirect and an inject on the
    // same call fight over who goes first, and that's not a fight i want to referee
    @Inject(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/tutorial/Tutorial;onInput(Lnet/minecraft/client/player/ClientInput;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void startBaritoneSprint(CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer(self);
        if (baritone == null || ((InputOverrideHandler) baritone.getInputOverrideHandler()).sprintLocked()) {
            return;
        }
        SprintStateEvent event = new SprintStateEvent();
        baritone.getGameEventHandler().onPlayerSprintState(event);
        if (SPRINT_LOG) {
            System.out.println("[sprint] tick: event " + event.getState() + ", sprinting " + self.isSprinting() + ", can start " + this.canStartSprinting()
                    + ", forward " + self.input.hasForwardImpulse() + " " + self.input.getMoveVector().y + ", keys " + self.input.keyPresses
                    + ", hit " + self.horizontalCollision + " minor " + self.minorHorizontalCollision + ", slowly " + self.isMovingSlowly()
                    + ", using " + self.isUsingItem() + ", at " + self.position());
        }
        // only ever start, never stop. null and false leave it to vanilla (or vfp) exactly like before.
        // once we're sprinting canStartSprinting is false, so vanilla's start block skips and its stop checks still run
        if (!Boolean.TRUE.equals(event.getState()) || !this.canStartSprinting()) {
            return;
        }
        // vanilla's canStartSprinting checks this too, but vfp's old rules read a move vector its own slowdown
        // inject may not have shrunk yet (same anchor as us, no order), so a sneaking bot would sprint. 1.21.4 can't
        if (self.isMovingSlowly() && !self.isUnderWater()) {
            return;
        }
        self.setSprinting(true);
    }

    @Inject(
            method = "rideTick",
            at = @At(
                    value = "HEAD"
            )
    )
    private void updateRidden(CallbackInfo cb) {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer((LocalPlayer) (Object) this);
        if (baritone != null) {
            ((LookBehavior) baritone.getLookBehavior()).pig();
        }
    }

    @Redirect(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;tryToStartFallFlying()Z"
            )
    )
    private boolean tryToStartFallFlying(final LocalPlayer instance) {
        IBaritone baritone = BaritoneAPI.getProvider().getBaritoneForPlayer(instance);
        if (baritone != null && baritone.getPathingBehavior().isPathing()) {
            return false;
        }
        return instance.tryToStartFallFlying();
    }
}
