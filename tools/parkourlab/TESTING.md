# Parkour Lab v10 (bot v28)

A test course for Soprano's parkour: 28 sections, each aimed at one kind of jump, with a finale that strings a bit of every section together, and three proper triple neos in a row after it. Next to it, in rows to the south, the CubeCraft levels you recorded, rebuilt block for block, each a course of its own.

The Lab is built at **x 1000, y 150, z 1000**, floating in the air, and runs east (+x) for about 955 blocks. Gold pads are checkpoints. Fall below y 140, or into lava, and you're put back on your last one.

## What's new in bot v28 (course v10: section 28 is new, nothing before it has moved)

**The same block, deadly here and the course there.** Seen on a level nobody had recorded: glass that puts you back near the start, and the same glass further on is what you're meant to stand on. The bot died on the first, got to the second, and then went down by itself, with the server having done nothing. Section 28 ("The same glass") is that: glass straight ahead that puts you back, and then the same glass, joined to it, as the only way on.

What was wrong:

- **Finding out that a block is fine dropped the path in hand.** Whatever `FallFloor` learned, good or bad, cancelled the path, because learning something bad means having just been teleported. A block's known to be fine two seconds after it was stood on, so that was in the middle of the next jump or the one after. It only happened with a kind of block that had put us back before. Only a put back drops the path now (`FallFloor.learned`).
- **One block was held against everything it's joined to**, up to 64 blocks off, and three of them against the whole kind. On a Dam the glass is one piece, from the lake up through every pillar. Now it's the block that did it, the ones right beside it and the floor it's part of that are ruled out. The rest of its kind only gets dearer (`suspect`), less so further off, and not at all once a nearer one has been fine.
- The clock for "not getting past this movement" kept running through a put back, and ran out half way up the next go. It starts over.
- A put back that taught it nothing new left the same path in place, and it made the same jump again, twelve times running. It plans again after every one.

Two jumps the scout never thought of without a recording: round a pillar to a block one up behind it, and up into a ladder that starts over your head. With those there's a way through Dam that keeps off everything that puts you back.

**The levels send you back to their start.** The server has no checkpoints in these; ours were where whoever recorded it had stood still for a bit, one of them a ledge there's no way off. (Practising from a stop with `/function parkourlab:level/<name>/cp/<n>` still puts you back on that stop.)

**In game, one build, one try each** (harness/final28.sh), a fall is back to the start:

| Level | nobody's recorded it | with its recording |
|---|---|---|
| Snow | 24 s | 30 s |
| Candy | 24 s | 24 s |
| Chess | 50 s | 36 s |
| Dam | **200 s, 6 falls** (v27: not finished) | 68 s |
| Aqua | 48 s | 34 s |
| Aqua 3, the water part | 14 s | 14 s |
| Hell | 48 s | 50 s |
| Desert | 48 s | 50 s |
| River | 28 s | 22 s |
| Wheat | 38 s | 34 s |
| Chess (hard) | 42 s | 48 s |
| Desert 2 | 60 s | 56 s |
| Endurance | 194 s, 1 fall | 186 s |
| Endurance 2 | 92 s | 90 s |
| Chess (harder) | 60 s | 58 s |
| **All fifteen** | **970 s, all finished** | **800 s, 0 falls** |

The Lab as one `#goto`: 28 sections in 311 s with one fall, onto section 28's bad glass, and then over the good glass to the finish. From its checkpoints (1 to 27): 374 s, 0 falls. Section 28 after dying on its glass on purpose, up to three times: four games, 11.7 to 11.8 s, 0 falls, one plan each. (v27 got through it too, but threw its plan away twice on the good glass, once in mid air. It got away with that because there was hardly anything left to plan.)

Dam with nothing recorded, twice: 192 s with 5 falls and 200 s with 6. Those are the blocks it can't know about until it has stood on one.

## What was new in bot v27 (same course; the levels put you back where the real ones do)

**The levels were too kind.** Half of them only had the blocks in their put-back list that somebody had happened to fall on. v26's "0 falls" on Dam was over a copy that let it stand on the oak, the glass and the concrete that the real one puts you back from; on the server it was put back five times and never finished. Now a level puts you back for every kind of block its recording never stood on (stairs and slabs too), and for the fall line at the feet, where the recording says it is. v26 again on those, with nothing remembered: Dam 5 falls and not finished in 300 s, Endurance 4 falls.

**A recording is good wherever the map is.** A server gives every player a copy of a map of their own, somewhere else, so ways learned at fixed coordinates never came up again. `KnownCourses` goes by the blocks instead: a recording's own footing, laid over what's round the start, has to be the same kinds in the same places (85 %, of up to 80 places). Then the recording says which kinds of block are course and which aren't, and where the way goes on from any spot on it, also when that's no jump the planner would think of: two up by way of a fence post over a ladder, Dam's fourth stop. The bot still works its own way out, it doesn't follow the recording. Setting: `useRecordings` (on). It reads what's in `baritone/recordings`, a second or so for each new one the first time and out of `known-courses.json` after that.

**On a map nobody's recorded it learns faster.** One put back makes that whole kind of block suspect, not just the patch it was on, and once blocks round here have put us back, the kinds that have been fine to stand on are worth more than the ones not tried. Prices, not bans: River has logs in its trees and in its course.

What had it fall, or fall over and over:

- After a fall the scout used to hand over to the recorded way, piece by piece. On Aqua 3 that walked it into a hanging block of water with no way on, eight times running. That's gone: a recorded way is only followed when the scout finds nothing.
- The path executor gave up on a movement in mid air ("Haven't got past movement"), over the right block, and it came down on the wrong one. It waits for something underfoot.
- **Slime.** Coming down on slime where the jump ends counted as landed, on the way back up, and the next jump went from half way up the bounce. It sneaks now, which takes the bounce out, and a jump off slime waits until it's still, however it got there.
- A jump that's been missed and never landed costs more every time, past what a block that only looks wrong does. River: the same jump off the same slime for five minutes.
- **In the water the pilot's keys are the ones pressed.** `Movement` held space whenever the feet were under where it was going, so a hop that meant to sink a little first for the speed went off the top of a bob instead, and into Aqua 3's last column with only the head in it. And the sim wasn't told the player was in water, so it never swam up out of the bottom of one by itself; the space held for the wrong reason had been hiding that.
- A ledge search that ran out of time half way was kept as "there's none", and the scout's didn't know what puts you back.

**In game, one build, one try each** (harness/final27.sh):

| Level | with its recording | nobody's recorded it |
|---|---|---|
| Snow | 26 s | 18 s |
| Candy | 24 s | 24 s |
| Chess | 36 s | 46 s |
| Dam | 66 s | **6 falls, not finished in 300 s** |
| Aqua | 34 s | 42 s |
| Aqua 3, the water part | 14 s | 14 s |
| Hell | 48 s | 44 s |
| Desert | 50 s | 48 s |
| River | 22 s | 26 s |
| Wheat | 34 s | 38 s |
| Chess (hard) | 46 s | 42 s |
| Desert 2 | 54 s | 56 s |
| Endurance | 186 s | 194 s, **1 fall** |
| Endurance 2 | 88 s | 92 s |
| Chess (harder) | 56 s | 60 s |
| **All fifteen** | **784 s, 0 falls** | 13 of 15 with 0 falls |

The Lab as one `#goto`: 27 sections, 295 s, 0 falls. The build before this one (the jump off slime is all that's different) did the Lab from its checkpoints in 376 s, and in 370 s with nothing remembered, 0 falls in both. River five times over, 0 falls.

The release jar itself, not the classes it's made from, did Dam (76 s), River (22 s) and the Aqua 3 water (14 s), 0 falls. Worth doing: the first build of it threw on every search, the file `KnownCourses` keeps went by field names and ProGuard renames those.

**What's not solved.** Dam without a recording: it learns the glass, the oak, the concrete one after the other, and from the stop between the fence and the ladder it finds no way on. And the times above are for courses it was made on; the recordings are of the same maps they're tested on, which is the point of them, but says nothing about a map with neither.

## What was new in bot v26 (course v9: section 27 is new, nothing before it had moved)

**Three proper triple neos in a row** (section 27, "Triple neos in a row"): straight in line, each wall three thick and right behind the block the last neo came down on, one block in between. Then the same three with the open side on the other hand.

There's no stopping on the blocks between and no run up off them. So a row of them is one move, from the runway to the last block (`MovementNeo.chain`, `RunNeo` with `neos` > 1): hop along the runway, off its edge, jump held, each block between touched for the one tick, the box tucked in behind the wall's end for that tick and out past the next wall's side on the jump. Every tick the rest of it is played out in the sim, two walls ahead, and the speed's kept to what the row wants (four blocks a bounce) by letting go of the keys for a tick here and there. Up to five in a row.

- The running neo needs **seven blocks of runway, not twelve**. Which spots a run lands from comes in stretches about a quarter of a block long, one a tick of hopping apart, the same for one neo or five in a row. From the middle of one, with two hops on the way: 100 of 100 goes with the aim wobbling (one neo), 40 of 40 from each of six spots (three and five in a row). Off a single hop it's 67 to 95 of 100, so it doesn't.
- No more working the run up out for seconds: it starts from the nearest of those spots.
- A neo's run up starts from its spot in passing, not from up at the wall and back.
- The path executor's stopwatch doesn't cancel a jump in mid air any more ("this movement has taken too long").

**Faster.** Where a pass over the fifteen levels went, with a stopwatch in the log (`SOPRANO_TIME_LOG`, harness/tt.py): of 1010 s, 358 were spent standing at the start working the way out, 36 standing before a jump, and most of the rest in the air. So the jumps are left alone and it's the thinking that's cut:

- No long search before the course scout. The path search looked at the clock every 64 blocks, and on a course that's five seconds, for an answer that was thrown away. It hands over after 0.4 s now, if it's slow going.
- Looking into a jump is limited by the work done (ticks of sim) and not by the time taken. Most of the time went on jumps that don't exist. It also means **the way found is the same every time and on every computer**: a busy moment used to be enough for a jump not to be found and another way taken (one of them by way of a block on Wheat that puts you back).
- The sim only looks as far round the player as blocks can stick out of their cells: the same answers, tick for tick (`SpillTest`), for a sixth of the looking.
- The whole way is **rehearsed** before setting off: every jump on it flown by the pilot that will do it. What the planner believes and the pilot won't do is replaced up front, where it used to be five seconds' standing about in the middle of the course.
- A jump that won't go from exactly where the bot has come to a stop is planned again from right there, a tenth of a second, and has to land from a centimetre round it.
- **The bot's own way first, a recorded one if that has a fall or finds nothing.** A recording is a person's run with every detour in it. Following them this build took 942 s for the fifteen, its own way 740.

And what had it fall on the way here:

- Standing on the *edge* of a block next door counted as standing on nothing in particular. On a course all of one thing that's now a price (Wheat: the lip of an upside down stair on a balcony).
- A jump out of water went without its sprint for a tick, the game's own "in water" being a tick old (section 25, short by 4 cm). The real jumps out of water are now where the sim says to 0.0000.
- Falling fast into a single block of water isn't a landing: it goes out of the bottom. Now it has to stop the fall, with some to spare, and without the feet hanging far out of the bottom (Desert, Aqua 3).

**In game, one build, one try each** (harness/final26.sh). 0 falls in all of it:

| Level | nothing remembered: v25 | v26 | with the recorded ways there: v25 | v26 |
|---|---|---|---|---|
| Snow | 24 s | 18 s | 48 s | 18 s |
| Candy | 28 s | 24 s | 22 s | 24 s |
| Chess | 56 s | 48 s | 42 s | 48 s |
| Dam | 44 s | 32 s | 84 s | 34 s |
| Aqua | 90 s | 48 s | 40 s | 50 s |
| Aqua 3, the water part | 22 s | 16 s | 16 s | 14 s |
| Hell | 78 s | 48 s | 44 s | 50 s |
| Desert | 50 s | 48 s | 50 s | 48 s |
| River | 36 s | 28 s | 24 s | 30 s |
| Wheat | 70 s | 38 s | 34 s | 38 s |
| Chess (hard) | 80 s | 48 s | 58 s | 50 s |
| Desert 2 | 80 s | 54 s | 134 s | 60 s |
| Endurance | 156 s | 144 s | 210 s | 124 s |
| Endurance 2 | 114 s | 92 s | 158 s | 92 s |
| Chess (harder) | 102 s | 68 s | 78 s | 68 s |
| **All fifteen** | 1030 s | **754 s** | 1042 s | **748 s** |
| The Lab as one `#goto` | | | 359 s (26 sections) | **287 s** (27) |
| The Lab from its checkpoints | 436 s (26) | **371 s** (27) | 390 s (26) | **377 s** (27) |

Section 27 on its own: 6 of 6 the first time it was flown, 17 to 18 s since. The levels with water in them again after the last fix: Aqua 3 ten times, Desert three, section 25 three, 0 falls. Earlier builds on the way here had seven falls between them (Hell, Wheat twice, Chess (harder) following its recording, Aqua 3 twice, section 25), and Desert going round in circles once; each is one of the fixes above, but for Chess (harder)'s, which was following the recording and hasn't been looked into.

This was all on a two core machine that draws the game on the processor as well. The thinking uses up to four at once, so it should be shorter on a real one; not measured.

## What was new in bot v25 (same course, same fifteen levels)

**It finishes levels nobody has shown it without falling.** v24 found its own way through, and paid for it: most of the falls in a pass were the bot finding out which blocks put it back, by standing on them. A player doesn't have to: they look. So does the bot now (`SceneryLook`).

Nothing in the blocks says which ones put you back. What does tell them apart, on the recorded levels, is how much of the same shows side by side:

- nearly every block a recording stood on shows a patch of 22 or less of its kind; nearly every one beside the course that puts you back shows 60 or more (a river, a beach, a glass floor)
- what *shows*, not what it's joined to underneath: River's stepping stones are the top of a rock of 131,156 blocks
- nobody ever stood on leaves
- a course mostly goes on in what it's made of, and further down than both its ends is towards the fall

It's a price and not a rule. Where the only way is along the ground it goes along the ground, and a patch it has stood on and been fine is fine. What a jump brushes on the way counts as well as where it ends (Wheat: a run up by way of the leaves beside it). Ground that looks to put you back is there to be jumped over, level with the course or not.

And four misses that weren't about knowing:

- The scout works out every hop of two blocks or more with the sim. The grid's own (`MovementParkour`, `MovementNeo`) are flown by feel, and Endurance's 1543 96 1155 to 1543 97 1153, off a single block just stepped up onto, was missed the first time in every run.
- A diagonal step from stair to stair dips half a block with the middle of us over the corner. That was "not where we should be", the path was dropped in the middle of the step, and we slid off (Aqua's ring of stairs).
- No cutting corners on ice: a diagonal at the end of a strip of it goes on the way it was going, off the side (the Lab's section 19, found by the check below).
- Only the very thing the start and the finish stand on is sure to be fine, not whatever is near them.

**In game, nothing remembered** (harness/blind25.sh, the game started afresh before each pass, one try a level). The second and third passes are one build; the last is that and the ice below:

| Level | v24 (two passes) | v25 (three passes, 0 falls in all of them) | v25 as it is, 0 falls |
|---|---|---|---|
| Snow | 24 s and 22 s, 0 and 0 falls | 22, 26 and 22 s | 24 s |
| Candy | 28 s and 26 s, 0 and 0 falls | 26, 26 and 26 s | 28 s |
| Chess | 50 s and 48 s, 0 and 0 falls | 56, 58 and 54 s | 56 s |
| Dam | 50 s and 50 s, 1 and 1 falls | 48, 44 and 46 s | 44 s |
| Aqua | 40 s and 50 s, 0 and 0 falls | 88, 96 and 76 s | 90 s |
| Aqua 3, the water part | 24 s and 20 s, 0 and 0 falls | 22, 24 and 22 s | 22 s |
| Hell | 58 s and 56 s, 0 and 0 falls | 76, 82 and 78 s | 78 s |
| Desert | 82 s and 86 s, 2 and 2 falls | 50, 52 and 50 s | 50 s |
| River | 110 s and 162 s, 7 and 10 falls | 36, 38 and 36 s | 36 s |
| Wheat | 122 s and 124 s, 1 and 1 falls | 74, 114 and 116 s | 70 s |
| Chess (hard) | 136 s and 120 s, 0 and 0 falls | 82, 76 and 78 s | 80 s |
| Desert 2 | 266 s and 222 s, 1 and 1 falls | 90, 78 and 80 s | 80 s |
| Endurance | 132 s and 130 s, 1 and 1 falls | 154, 154 and 156 s | 156 s |
| Endurance 2 | 254 s and 246 s, 5 and 6 falls | 116, 108 and 118 s | 114 s |
| Chess (harder) | 106 s and 96 s, 0 and 0 falls | 110, 102 and 106 s | 102 s |
| **All fifteen** | 1482 s and 1458 s, **18 and 22 falls** | 1050, 1078 and 1064 s, **0 falls** | 1030 s, **0 falls** |

**What this does and doesn't say.** These are the fifteen levels it was made on. The numbers it goes by (from 24 it starts to look like scenery, from 60 it does) are one pair for all of them. Leaving each level out in turn and asking the other fourteen for the best single cut gives 40 to 50 every time but one (without Chess (hard) it's 120, which would miss Chess (hard)'s own scenery), and 22 to 30 is as good to within a hundredth (harness/offline/loo.py). It isn't always right: 23% of the blocks stood on in Snow look like scenery to it, and 90% of the few dozen that put you back beside Wheat's course, all small bits, don't. On about half of the levels "puts you back" is the Lab's own rule, everything the recording never stood on, not something seen on the server; Desert's sand is. Things that look like part of the course and aren't can't be told from it by this: small loose pieces of scenery beside the way.

**On something it wasn't made on**: the Lab's own 26 sections, nothing remembered (harness/last25.sh). Built by hand and not a server's, with nothing under them, so no test of telling scenery apart, but nothing in v24 or v25 had been tuned on them. First time: 26 of 26, one fall (section 19's ice, five times out of five). With that fixed: 26 of 26, 0 falls, 436 s, and section 19 four more times without one.

**With the recorded ways** (harness/final25.sh, the build before the ice): all fifteen, 0 falls, one try each: River 24 s, Snow 48 s, Candy 22 s, Chess 42 s, Dam 84 s, Aqua 40 s, Hell 44 s, Desert 50 s, Aqua 3 water 16 s, Wheat 34 s, Chess (hard) 58 s, Desert 2 134 s, Endurance 210 s, Endurance 2 158 s, Chess (harder) 78 s. The Lab as one `#goto`: 359 s, 0 falls (v24: 343 s). From its checkpoints: 390 s, 0 falls (v24: 414 s, one).

## What's new in bot v24 (same course, same fifteen levels)

**The bot finishes levels nobody has shown it the way through.** Up to v23 a hard level needed a recording: with nothing remembered v23 finished 4 of the 15. v24 finishes all 15.

What was in the way was not the jumps, it was knowing which ones to look at. A* works out every jump it might take from a block before it goes on to the next one, runs out of time a few blocks out, and hands back whatever got nearest the finish in a straight line; courses wind, so that's a dead end. Everything that made the hard jumps happen in v18 to v23 was hung on the remembered way.

- **`CourseScout`**: when the search can't get all the way to an exact goal nearby, the bot stands still and works out the *whole* way first. Every jump whose shape says it could be one is taken to work, at a price; the cheapest whole way to the goal is found on that promise; only the jumps on it are worked out (the rule, then a quick search, then the full one), and the way is found again. What nobody needs is never worked out. What has been looked into is remembered, so the next time round after a put back takes seconds.
- A jump that misses makes the ones like it dearer (from about there to about there): a roof over a path is three hundred leaps down that all miss.
- Big floors are looked at last: under a course, that's what puts you back.
- When nothing gets there that keeps off everything that has put us back, some of that was wrong: through as little of it as there's a way with.
- Setting: `scoutCourses` (on). It needs `allowTungstenJumps`, and `allowBreak` off. A recording near the bot wins over it for as long as it works.

**What a put back means** (`FallFloor`), wrong in seven ways:

- One put back ruled out every block of that kind for 64 blocks round. River's trees put you back and are made of the logs the course goes over. Now it's that block and what it's joined to; three separate ones with none ever fine are the kind.
- Put back in the air, it was the height that was ruled out ("stay above y 94", with the finish at y 92), or the block it had *taken off* from. It's the block about to be landed on.
- Leaving a practice mode counted as a put back, and ruled out the block the level starts on.
- The server not taking a move and pulling you back to where you were a moment ago isn't a put back. (The first time. The same block twice is the block.)
- A put back to the same height, off a level hop, taught nothing at all, so the bot did it again.
- For a tick after a teleport the game still says which block you were on before it. "Put onto this, so it's fine" then cleared the block that had just put us back: the reason a floor was tried again and again.
- The move that missed wasn't always the one that got the blame (`RouteMemory.jumped`): a hop that came down on the floor under the course, and the first step along that floor was marked down for it.

**In game, nothing remembered** (test client, settings of a real install, empty `routes.json`, one try each; harness/scout.sh):

| Level | v23 | v24, first full pass | the pass before last | v24 as it is | v24 as it is, again |
|---|---|---|---|---|---|
| Snow | not done | 20 s, 0 falls | 28 s, 0 falls | **24 s, 0 falls** | **22 s, 0 falls** |
| Candy | 26 s, 1 fall | 26 s, 0 falls | 28 s, 0 falls | **28 s, 0 falls** | **26 s, 0 falls** |
| Chess | 46 s, 0 falls | 46 s, 0 falls | 50 s, 0 falls | **50 s, 0 falls** | **48 s, 0 falls** |
| Dam | 40 s, 0 falls | 48 s, 1 fall | 56 s, 1 fall | **50 s, 1 fall** | **50 s, 1 fall** |
| Aqua | checkpoint 4 of 8 | 42 s, 0 falls | 42 s, 0 falls | **40 s, 0 falls** | **50 s, 0 falls** |
| Aqua 3, the water part | not done | 40 s, 1 fall | not done | **24 s, 0 falls** | **20 s, 0 falls** |
| Hell | checkpoint 3 of 8 | 54 s, 0 falls | 56 s, 0 falls | **58 s, 0 falls** | **56 s, 0 falls** |
| Desert | checkpoint 3 of 8 | 86 s, 2 falls | 82 s, 2 falls | **82 s, 2 falls** | **86 s, 2 falls** |
| River | 34 s, 2 falls | 134 s, 6 falls | 124 s, 9 falls | **110 s, 7 falls** | **162 s, 10 falls** |
| Wheat | not done | 134 s, 3 falls | 106 s, 1 fall | **122 s, 1 fall** | **124 s, 1 fall** |
| Chess (hard) | checkpoint 3 of 8 | 104 s, 0 falls | 124 s, 0 falls | **136 s, 0 falls** | **120 s, 0 falls** |
| Desert 2 | checkpoint 1 of 6 | 164 s, 1 fall | 242 s, 1 fall | **266 s, 1 fall** | **222 s, 1 fall** |
| Endurance | checkpoint 20 of 43 | 126 s, 1 fall | 132 s, 1 fall | **132 s, 1 fall** | **130 s, 1 fall** |
| Endurance 2 | checkpoint 1 of 20 | 352 s, 11 falls | 246 s, 5 falls | **254 s, 5 falls** | **246 s, 6 falls** |
| Chess (harder) | not done | 104 s, 0 falls | 96 s, 0 falls | **106 s, 0 falls** | **96 s, 0 falls** |

(The first two passes are earlier builds, each with what it showed up fixed after it; the last two are the same build, 30 levels out of 30; the game started afresh before each, once. The water part of Aqua 3 was the one that didn't always go: a drop into a lone block of water goes a block and a half under before it turns, and that was called a fall. Since that was fixed: six out of six. Endurance 2's and River's falls are fewer since a put back stopped clearing the very block that did it.)

The times include the working out. Most of the falls are the bot finding out what puts it back: nothing in the blocks says so, and a player finds out the same way. **These are the fifteen levels it was made on.** How it does on one it has never seen is not known until it's tried on some.

**With the recorded ways** (harness/routes24.sh), one try each: all fifteen finished with 0 falls. River 24 s, Snow 56 s (three more the same day: 60, 22 and 22 s), Candy 20 s, Chess 42 s, Dam 76 s, Aqua 40 s, Hell 46 s, Desert 48 s, Aqua 3 water 16 s, Wheat 34 s, Chess (hard) 52 s, Desert 2 134 s, Endurance 182 s, Endurance 2 142 s, Chess (harder) 68 s. The Lab as one `#goto`: 343 s, 0 falls (v23: 323 s). The Lab from its checkpoints: 414 s with one fall (v23: 377 s, none). **The fall is section 15's neo from 1514 157 1021**, one of Baritone's own moves, and it fell once more in five tries of that section on its own. Nothing in v24 touches that move, but I haven't run v23 enough times on it to say it did the same.

Offline: `CourseScoutTest` (a course that winds away from its finish, round the outside of a floor that puts you back, through it when there's no other way, under a low ceiling, and no way at all) and `FallFloorTest` are new. harness/offline/scoutall.sh scouts every level without the game.

## What's new in bot v23 (same course, v8, and six more levels)

Six more recordings (17 December: Desert 2, Endurance 2, Snow, the water part of Aqua 3, Wheat, River) are levels in the Lab now, fifteen in all. v22 finished two of the six (River, Snow). What stopped it on the other four, and what v23 does about it:

- **A long way down onto slime and up onto the next block** (Wheat: 9 down and 11 across; Endurance 2: 15 down and 13 across, and 11 down and 14 across; Desert 2: 4 down onto slime two blocks beside the straight line, off a slab). Further down and further across than any jump A* asks about, and the world a search was handed stopped five blocks under the lower end. New `BounceLeap`, a search with a handful of numbers: where on the block to start the run, which way, which tick to jump (or none: off the edge at a run), forward held to the bounce; then from each different bounce a yaw, and how long to go on holding forward. Half a second each. It is asked for wherever the remembered way came down on slime between two of its cells (`trailLeap`), the slime the recorded player's own, under the cell or under the cell next door (caught with the edge of the feet). The rule's own bounce candidates go out to 14 across and 16 down as well, which is enough for Wheat's without the search.
- **Two bounces in a row** (Desert 2: off the top of a ladder, slime, slime, onto the top of the next ladder; Endurance 2: ten down, slime, slime, twenty blocks across). The same search with a stage in the middle: from each first bounce a yaw at the second slime.
- **The landing may be the edge of the block.** Endurance 2's eleven-down bounce comes down with the feet on the edge of a single block and the middle of the player half a block outside it. Counted as a miss before; now a few ticks of the speed it came in with, or a step at the middle of the block, take the rest of the player onto it.
- **The executor threw the plan away.** A movement is asked again what it costs before it is played, and a leap was asked as a plain leap: ten seconds of search, nothing, and the bot standing at the top of Desert 2's first slime with the plan in its hand. The leaps by way of slime are remembered with their slime, and are a search kind of their own (`BOUNCE_LEAP`): asked as `BOUNCE` they shared their answer with whatever A* had asked about the same two blocks by way of the slime it guessed at, and only the first of the two was ever worked out.
- **The water part of Aqua 3**: single blocks of water hanging in the air, swum through one to the next. Three things were missing. Out of one block *up* into a column whose bottom block is two up (the jump only looked two up for the column's *top*). *Down* into the side of a column further off than a hop out of the top of a water block goes: the rule now lets go and sinks to the bottom of its own water first, then swims up and out of the side of it, the way the recorded player did (a block or two less of a fall, so the column catches the top of the player higher up and slower); caught with the feet under the column it holds space and swims up into it. And a column with every other block missing is one column: the player is taller than the gap, so space held in one block swims on up into the next.
- **A loop in a recording.** Endurance 2 goes all the way round and up, and then back over the same slime from higher for the bigger bounce; and the recorded player once jumped down the wrong side onto a checkpoint block and flew back to where that was. Both were learned as "walked back, what's between goes", which left a way with a hole in it (the bot was asked to bounce to somewhere the first bounce doesn't reach). A loop that is flown back onto is put back, and down onto slime the way has been over before and up off it higher than the first time keeps what's between.
- **"Basic" jumps the bot wouldn't take.** Desert 2: two over and one down off a slab, round a fence hung at head height. The jump net (the one that learned which jumps aren't worth simulating) is sure it won't work, so the sim was never asked, and the full search is only run for a jump the trail made cell to cell, which off the edge of one slab and onto the edge of another it isn't (the cells are the ones next door, one lower). Where searches from the very block the bot stands on have been coming up empty for four seconds, the way's own next jump is now asked whatever the net makes of it, and worked out in full. Only there: v22 tried asking early everywhere and it cost a fall on the Lab.
- **A slab as the takeoff** for a leap along the way (the way's cell is the slab's own, half a block up it).

**Three things wrong with the Lab itself**, found on the way, which is why a rebuilt level is worth more than the numbers of the first evening:

- *Fire.* The world's fire spread was on. A level with lava under wool and leaves burns down a block at a time: Endurance 2 lost one of a row of single blocks, and the bot stood in front of the gap for two minutes with "no path" three runs running. `load` now sets `fire_spread_radius_around_player 0`. **If your world has the levels built already, Hell has lava too: build the levels again** (`/function parkourlab:build_levels`).
- *Sand falls.* Building a level again cleared the old one with block updates, so its sand and concrete powder fell, and landed on the level as it was rebuilt. Wheat got a block of yellow concrete powder on top of one of its jumps. The clear is `strict` now (no updates).
- *Water that was running when the server froze it.* Aqua 3 has one block of falling water under a source: a column two high to swim up. The clean-up that takes out water that has run took that one too. A level's own running water is put back after.

For the six new levels **standing on a kind of whole block the recorded way never stood on is a fall** in the Lab (the real server does that for most of what is under a course, and a fallen bot wandering about on the floor tells nothing). The nine older levels are as they were.

**How v23 did, in game** (test client, the settings of a real install, a fresh copy of the routes every restart; the levels rebuilt with the three fixes above):

| Level (new) | v22, first try | v23, first try |
|---|---|---|
| Wheat | not done: stood at the first long drop onto slime | **done, 38 s, 0 falls** |
| Endurance 2 | checkpoint 3 of 22, then the same | **done, 158 s, 0 falls** (160 s, 0 falls the run before) |
| Desert 2 | checkpoint 1 of 6, the same | **done, 124 s, 0 falls** (118 s and 120 s in two more) |
| Aqua 3, the water part | never left the start | **done every time, 14 to 28 s, with one fall in three runs of four**: the drop into the side of the column misses about every other time, and is taken again from the start |
| River | done, 24 s, 0 falls | done, 20 s, 0 falls |
| Snow | done, 38 s, 0 falls | done, 36 s, 0 falls |

(v22's numbers are from the first evening, before the fall rule above and with the world as it was.)

| Level (older) | v22 | v23 |
|---|---|---|
| Aqua | 38 s, 0 falls | 36 s, 0 falls (twice) |
| Candy | 22 s, 0 falls | 22 s, 0 falls |
| Chess | 40 s, 0 falls | 40 s, 0 falls |
| Hell | 44 s, 0 falls | 44 s, 0 falls |
| Chess (hard) | 50 s, 0 falls | 50 s, 0 falls |
| Chess (harder) | 74 s, 0 falls | 74 s and 74 s, 0 falls |
| Dam | 58 s, 0 falls | 74 s, 0 falls |
| Desert | 50 s, 0 falls | 48 s, 0 falls (see below: a build on the way stopped at checkpoint 3 of 8) |
| Endurance | 182 s, 0 falls | **three runs: 182 s with 0 falls, and 190 s and 202 s with one fall each, the same jump both times** |

| | v22 | v23 |
|---|---|---|
| The whole Lab as one `#goto` | 281 s and 303 s, 0 falls | 323 s, 0 falls (one run) |
| The whole Lab, each section from its checkpoint | 468 s and 386 s, 0 falls | 377 s, 0 falls (one run) |

Offline: the 22 JUnit classes of before and `EdgeNeoTest` pass, and so do the new `BounceLeapTest` (Wheat's, Endurance 2's and Desert 2's shapes on a made up map, and nothing without the slime), `WaterDropTest` (down into the side of a column, from a column and from a single block, and nothing with no column there) and two more cases in `RouteMemoryTest` (the two loops).

**On the way there.**
- *Old Desert stopped at checkpoint 3 of 8 on one build.* Three across and two down from one water block into another is a 30 tick hop out of the top. The new "sink and swim out of the side" took it over and made it 71 ticks, so A* went the other way round, by a four block fall into that single block of water, which goes straight through it. v22's code on the same world did the level in 48 s, which is how it was told from the world having changed. The sink is now only for where the hop, played out first, doesn't get there.
- *The wanted jump asked everywhere a search had come up empty* put full searches in the queue all along Endurance 2 (a search comes up empty for a moment at every other block while the jump on is being worked out). It waits four seconds of being stuck on the block now.
- *Standing on "a kind of block the way never stood on"* at first counted wheat, flowers, slabs and fence posts: on the edge of a block the middle of the player is over the cell next door, and Wheat put the bot back twelve times running. Whole blocks only.

**What's left.**
- **Old Endurance, one jump** (a four block jump of Baritone's own, straight after a hop onto a single block at 1557 97 1135): fell in two runs of three. The hop leaves the player a hundredth of a block further along or less from run to run, and the jump after it is on that edge. v22 had three clean runs of this level and I can point at nothing in v23 that touches it, but that is not the same as knowing it isn't worse.
- **The water part falls about every other run** (and gets there on the next go). Coming into a single block of water from the hop before it, the bot is still sinking and goes out of the bottom of it for a moment ("fell", every run, and it floats back up); the miss at the column afterwards has no trace in the log, the put back cuts it off.
- **Two slow places on Desert 2, 40 s each.** After the two bounces the bot stands on the ladder's top with a path three blocks long and waits for the jump after that to be worked out before it takes it; and at the slab before the hung fence it is 25 s before "stuck for four seconds" is noticed (the searches that have to come up empty first take that long) and 8 more for the search.
- A leap by way of slime is not checked the way the full search's plans are (flown five times with the start a hair off). In game it is searched again from where the bot stands, and none missed in these runs.
- The sim does not push the player in running water. Aqua 3's one block of it has nothing next to it to run towards, so there is nothing to push; a level with a real stream would be wrong.
- One run each of the Lab on the last build, not v21's seven; and the six new levels have two to four runs each.
- The notes of v22 still stand: what the fall learning has learned is not saved, a ledge chain at a busy place takes 5 to 15 s, the Lab's finale waits somewhere (84 s in the `#goto` run).

**Tools added** (`harness/`): `new6.sh` (the six new levels), `relearn.sh` (the recordings learned again into a fresh copy of the routes, for when what a recording teaches has changed), `final23.sh` and `final23b.sh` (the tables above), and under `offline/`: `LearnDump.java` (the way a recording teaches, cell by cell, without the game), `seg.py`, `ground.py` and `slice.py` (the recorded player tick by tick, where they stood, and the blocks layer by layer). `CubeDebug`: `CUBE_BOUNCE` (a slime leap, one slime or two), `CUBE_BY_SLIME` (the same through the search's own entry), `CUBE_WATER` (out of a water block, from every moment of the bob, and why not).

Not done for this version: a screen recording from your own game (upstream asks for one on a pull request that changes what the bot does in game).

## What was new in bot v22 (same course, v8)

**All nine recorded levels, start to finish, no falls**, Dam included for the first time (it stopped at checkpoint 6 of 10 before). Chess (harder) is done three goes running in one game, 72 to 74 s, no falls and no stepping off.

**First, what v21's numbers left out.** v21 was tested with `learnFallFloor` off in the test client's settings (a leftover from an old experiment), and it is on by default. Two things only happen with it on, and neither was ever run: learning from being put back, and stepping off the course when there is no way on. Both went wrong in a real game, on Chess (harder):

- *Flying over a level and then starting it again was learned as a fall.* The teleport to the start read as "put back after falling to y 46", and for 64 blocks round every jump that comes down lower than that was refused: the stairs, and most of the level. Flying (creative, spectator, riding, gliding) is no longer tracked as falling, and a teleport that follows a command the player sent (`/function`, `/tp`, a clicked chat command) within two seconds is the command's doing, not a fall.
- *With no way on, the bot stepped off, three times.* That is a feature (a way back to the last checkpoint from somewhere with no way on) but it fired while the jump on was still being worked out. It now waits a minute at a spot whatever happens, up to two and a half while anything near is still queued, and never right after a search near has come back with a plan.

The test client now runs with a copy of the settings from a real install.

What else changed:

- **Chess (harder), the quartz block before the walls after stop 10** (the jump that needs speed onto the block and on to a single wall). The jump onto the block came to rest on the arm of the wall behind it, half a block up, with a hair of it under one side. From there every push towards the spot the next jump starts from was "off the floor" to the staging, so it pressed nothing and stood until the movement was called off, six seconds a go, again and again: a minute and a half each run after the first. It steps down off a perch now. Stop 8 to 9 was about 100 s and is 6 to 19 s.
- **The block before the stairs.** The bot waited half a minute there and then took a part path off the course onto a chess piece. The guide now carries a few cells of the trail from before where it joins it (so the blocks just behind are "on the way" and get asked about), and a part path whose cost says it's no way at all is not taken off the way while standing on it.
- **A fence over a ladder (Dam after stop 6).** A ladder is climbed by the cell the feet are in. With a fence in the cell over it, the way up is to hang on the ladder beside the post, pushing into it, and go round. New `Shuffle`: a search over two tick holds of the keys (eight ways to walk, with and without jump, or nothing) for getting from one small foothold to another by a ladder between them. The ledge chains use it where there is a ladder or a vine between two ledges and no jump: round the post from the strip of ladder top on one side of it to the other, and up the next ladder. The four block jump onto that strip is a jump pressed on the tick after running off the edge, which the chains now try too.
- **Round the end of a wall with no room for a run (Dam after stop 8).** New `EdgeNeo`. A block between two walls, the next block past the second wall a block up, a ladder's plate over where you land: the player who recorded it made it on the 25th go. Standing on the block you are inside the wall's line, so the jump can't start there. Two ticks of run along the edge, a hair off it, take you past the wall's line and off the block on the same tick, and on the tick after that the game still has you on the ground: the jump goes then and steers back in behind the wall. Found in under a second, played from wherever the bot really stands, and only tried when a ledge chain has nothing else. In game: first try.
- **A ladder over the head** is no ceiling: a block with a ladder hung in the cell above it can be landed on and jumped from (up into the ladder).
- **Ledge chains are told what puts you back** (what the fall learning has seen do it, and what the remembered trail never stood on) and no longer go by way of it. On Dam that was the glass: a chain over the top of the glass wall was found in 40 ms and flown three times.
- **What the trail stood on.** A trail goes by the cell the feet are in, which over the edge of a block is the cell next door, in the air. A block next to such a cell counts as on the way (a path one jump long onto Dam's wool was "no path"). A cell the trail only passed through (the next cell two or more up from it) is nowhere to land, and a floor next to the trail is only the trail's if the cell there has nothing of its own under it.
- **Being put back a block or two away is seen.** A checkpoint under two blocks from the block that sent you there was not a teleport to the fall learning (it looked for four blocks across or a rise), so the same landing went on being tried.
- **Dam, nine blocks off the top of the first ladder** (by way of the slime beside the line) took 50 to 70 s to start, once past the minute, which is two falls by stepping off. Three causes: the search for it was only asked for after the plain search for the same jump had said no (15 s); a failed search for a landing sent every other kind of search for that landing to the back of the queue, the one that finds it in half a second included; and its quick look had just too little budget. Both kinds are asked for together now, a search from the block the bot stands on ignores the landing's failures, a quick look by way of slime near the bot gets three times the budget, and a jump along the way that is further than any from standing is asked about as soon as the block before it is looked at. Stop 3 to 4: 7 s.
- **The Lab's level generator** put Dam's stop 7 in the air beside the ladder's plate (the ladder with the fence post over it): every fall after it began with another one. A stop next to a ladder now goes on the plate. If you built your world from the old datapack, `ParkourLab.zip` needs the two lines with `1140.82 28 1347.5` changed to `1140.82 28 1347.68` (`level/dam/cp/7` and `level/dam/fell`).

**How v22 did, in game** (a fresh copy of your routes every restart, the settings of a real install; build d402e7943 unless it says otherwise; the jar that was installed is built a few commits on, which add only a test, these notes and the harness scripts):

| Level | v21, first try | v22, first try |
|---|---|---|
| Aqua | done, 40 s, 0 falls | done, 38 s, 0 falls |
| Candy | done, 20 s, 0 falls | done, 22 s, 0 falls |
| Chess | done, 40 s, 0 falls | done, 40 s, 0 falls |
| Hell | done, 50 s, 0 falls | done, 44 s, 0 falls |
| Endurance | done, 180 s, 0 falls | done, 182 s, 0 falls |
| Chess (hard) | done, 100 s, 0 falls | done, 50 s, 0 falls |
| Chess (harder) | done, 76 s, 0 falls (`learnFallFloor` off; with it on, in a real game: not past the stairs) | done, 74 s, 0 falls; again in the same game: 72 s, 0 falls; after a teleport into the air over it and starting it again (the nearest the test client gets to flying over it): 72 s, 0 falls, no stepping off |
| Dam | checkpoint 6 of 10 | **done, 58 s, 0 falls** |
| Desert | done, 50 s, 0 falls | done, 50 s, 0 falls |

The same nine on the two builds before it: no falls either, Dam in 58 and 68 s, Chess (harder) 60 to 94 s in seven goes.

| | v21 | v22 |
|---|---|---|
| The whole Lab, each section from its checkpoint | 402 s, 0 falls | 468 s and 386 s, 0 falls in both (the finale took 113 s in the first and 37 s in the second) |
| The whole Lab as one `#goto` | 289 s, 0 falls | 281 s and 303 s, 0 falls in both |
| With the camera turned 140 degrees away | 416 s, 0 falls | 435 s, 0 falls (two builds before the installed one; not run again) |

Offline: the 22 JUnit classes of `pathing/tungsten`, `pathing/sim` and the Tungsten ones of `pathing/calc` pass, and a new one, `EdgeNeoTest` (a block between two walls on a made up map, the landing level and a block up, from four spots on the block).

**On the way there** (kept, because they are what the tables above are not): builds during this version fell on the Lab, where v21 never did.
- A whole-budget search from the block the bot stands on, moved up the queue (for Dam's first ladder), made the Lab's neo sections twice as slow, with a fall on a pad. Taken out again.
- The edge neo, tried for every pair of ledges, made Neo chains (16) take 71 s for 31. It is a last resort now.
- With the edge neo no longer tried first, a chain over the top of Dam's glass wall came back, until the ledge chains were told properly what the trail stood on.
- The jump to each leap target along the way asked for early (for Dam's nine blocks) was a hundred more searches in the queue on Triple neos (15): the bot took a slow rule neo instead of the jump it was waiting for and was called off in mid air, in two runs of four. It is only asked early for jumps further than any from standing now.
- One `#goto` run fell in section 11: a jump backed off a block and a half for its run up, out of its own box and into the box of the ten block leap that had just landed there, and the executor played the leap again from its landing. The executor no longer goes back to a Tungsten jump from anywhere but its takeoff (that one is not new in v22, as far as can be told, only rare).

**What's left.**
- What the fall learning has learned is kept for the session, not saved: a new game starts without it.
- A trail laid by flying through a course has cells nobody could stand in. The two rules above take care of the ones seen (Dam's), not of every such trail.
- A ledge chain at a place with a lot of small ledges still takes 5 to 15 s to work out on the test machine's one search thread (the fence: about 13 s).
- The Lab's finale took anything from 37 to 113 s in the runs from its checkpoint (v21: 64 s). No falls, but it stands and waits somewhere in the slow ones, and that has not been looked at.
- Three runs of the Lab on the installed build is not v21's seven. The falls listed above were each one run in a handful.

**Tools added** (`harness/`): `repro.py` (in the air over a level, the level started again, then `#goto`: the sequence from the real game), `lvcp.py` (a level from one of its checkpoints), `final22.sh` and `final22c.sh` (everything in the tables above, one after the other). `CubeDebug` (offline, one jump of a recorded level): `CUBE_SHUFFLE`, `CUBE_EDGE_NEO`, and `CUBE_BAD=glass` (blocks with that in their name put you back, the way the game tells a ledge chain).

Not done for this version: a screen recording from your own game (upstream asks for one on a pull request that changes what the bot does in game).

## What was new in bot v21 (same course, v8)

**The whole Lab, first try, no falls.** From a fresh copy of your routes, every section from its checkpoint: no falls in any of the runs (the numbers are in the table below; v20 on the same day, same routes: 7, 9 and 14 falls in three runs). As one `#goto` from the start to the last gold pad: no falls either. Eight of the nine recorded levels are done first try with no falls (Desert is new: no version got past its checkpoint 3 of 8 before); Dam gets to checkpoint 6 of 10 without falling and stops there.

What changed:

- **The game now does exactly what the bot worked out.** New setting `exactAimInJumps` (on). While a Tungsten jump is flown its aim goes on as asked: no `randomLooking113` wobble (a degree either way, every tick) and no rounding to mouse steps. Two more things the game did that the bot's physics didn't know about are held off for the length of the jump: letting go of forward and pressing it again inside vanilla's double tap window started a sprint nobody asked for, and whether a brush against a wall keeps the sprint was judged by where the free look camera pointed, so the same jump worked or didn't depending on which way you were looking. With all three, 178 of a run's 179 jumps were on the planned positions to the ten thousandth of a block (the other, out of water, to 6 thousandths). Turn it off on a server that looks for an aim too exact to be a mouse; the jump trace has the old wobble's effect in its OFF column.
- **Every in-game fall could then be replayed offline**, tick for tick, and fixed one by one:
  - A ladder caught with sideways speed was called done on the first tick in its cell and slid out the side (Combo, the finale). Done now means the slide ends inside the cell.
  - A jump handed over while the last one was still coming down took the touchdown for "came down off the landing" (three a run).
  - Out of water: the planner tried the jump from spots the real bob never reaches. It treads to the same two spots now, in the plan and in the game (Water blocks: was 0 of 12 offline and a fall most runs, now 12 of 12).
  - A running neo is fitted to where the bot really stands when it goes, instead of where the table said it would be (Triple neos fell twice a run).
  - A walk off onto slime that the planner hadn't drawn was called a fall half way down.
- **Neo chains (16) took 100 to 160 s, now about 38.** Three things: every background jump search gets a quick look (a third of a second) before any gets its whole budget, so the jump the path is waiting on no longer sits behind eight that come to nothing; the bot waits where a jump is being worked out instead of wandering off and back; and a block the server sends again unchanged no longer throws away everything worked out about that chunk.
- **Levels.** A searched jump is started from where its own plan starts (Chess (hard) stood on the stair before the diorite walls for good). The guide can join four recordings end to end, and a wander is never planned ahead from the end of a path (Chess (harder) turned round at its third block). The bot holds on to a ladder while it waits for the next jump (Dam's first ladder was gone from under it in two seconds), and a jump the bot searches for on the spot may not go by way of a block that puts you back.
- **A tick of sprint was lost whenever a new path arrived mid jump.** The path executor is swapped for a new one when the path planned ahead is spliced on (or a long path is cut), after the old one has already said "sprint" for the tick, and the game then asked the new one, which said no. One tick of walking instead of sprinting is 0.03 of a block, and a searched jump on Chess (harder) came up exactly that short. This one is in upstream Baritone too (`PathExecutor.trySplice`), it just never mattered there.
- **Desert, start to finish.** Five things it needed, none of them Desert's alone:
  - *A hop on the spot before a long jump off a single block*, the way you do the log after stop 3: the first jump with W alone (sprint only once it's in the air) comes down on the far end of the same block already moving, and the jump from there goes a block further than any from standing on it. The hop chain tries it from a few spots on the block and aimed wider to either side, so the post next to the landing is flown round.
  - *A run from a chosen spot at the back of the block*: where the run starts decides where it leaves the block (off its corner, a little nearer) and the line it flies.
  - *Space held in the air at a ladder.* The tick the feet come into a ladder's cell with space down is already a climb; without it that tick slides, and under a ladder one block long there is nothing to slide on to (the ladder after stop 4).
  - *A steered hop up onto a ledge right above*, in the ledge chains: from the top of one ladder round the corner of the pillar onto the top of the next (a fifth of a block of floor), then the step onto the slab. W is held at where the target is from where the speed is taking us and let go once that is on it. Ledge chains may now end next door when that is up (a step too high for an ascend), and a landing on a bottom slab is matched to the trail (the trail has the slab's own cell, the grid the one over it).
  - *Waiting where the way goes on.* The bot left the ladder's top a second before the chain up from it was worked out, because the guide's first cell was the slab above and not the ladder top it stood on.
- **Ledge chains were all being thrown away with exact aim on.** A chain was tried from 0.03 off its start, twice what the pilot allows itself before it goes, and three jumps on along a rim that never landed. Half that now (the offline `LedgesTest` caught it).
- **A vine that has grown sideways** no longer sends the climb off the top the wrong way (Slime to ladder's vine had, in the test world).

**How v21 did, in game** (a fresh copy of your routes every run, the same harness as below):

| | v20 | v21 |
|---|---|---|
| The whole Lab, each section from its checkpoint | 725 s / 9 falls, 862 s / 14, 625 s / 7 | the final build: **402 s, 0 falls**. The six runs on the builds before it: 374 to 439 s, 0 falls in each |
| The same with the camera turned 140 degrees away from the course | | **416 s, 0 falls** (earlier builds: 435 s and 463 s, 0 falls) |
| The whole Lab as one `#goto` | | **289 s, 0 falls** (an earlier build: 277 s, 0 falls) |
| Neo chains (16) | 100 to 160 s | 31 to 49 s |

| Level | before (best of any version) | v21, first try |
|---|---|---|
| Aqua | done, 36 s | done, 40 s, 0 falls |
| Candy | done, 24 s | done, 20 s, 0 falls |
| Chess | done, 45 s | done, 40 s, 0 falls |
| Hell | done, 128 s, 1 fall (v20: checkpoint 4 of 8) | done, 50 s, 0 falls |
| Endurance | done, 422 s, 1 fall | done, 180 s, 0 falls (all 43 checkpoints) |
| Chess (hard) | done, 101 s, 1 fall | done, 100 s, 0 falls (other goes: 48 and 126 s, 0 falls) |
| Chess (harder) | done once, 445 s, 3 falls (v20: not past the start) | done, 76 s, 0 falls (other goes on this version: 142, 146 and 174 s, 0 falls; one on a build before the sprint fix fell once) |
| Dam | checkpoint 6 of 10, with falls | checkpoint 6 of 10, 0 falls, then no way on (stopped at 240 s) |
| Desert | checkpoint 3 of 8 (every version) | **done, 50 s, 0 falls** |

**What's left.** Dam stops after checkpoint 6, standing on the wool pad before the fence. The way on is your `dam-ladder` recording: a four block jump onto the top of the ladder under the fence (a strip a fifth of a block wide, in the fence's own cell, which the grid has no node for), round the fence post by hanging on the ladder under it and pushing into the post, and up the next ladder. The bot's physics plays your recording of all three back to the hundredth of a block, so it can be planned; nothing in the planner puts the three together yet. It doesn't fall there, it has no way on, and when it has no way on it still gives up after its ten looks and stands.

One more thing seen and not fixed: a third go at Chess (harder) in the same game (the first two done in 146 s and 174 s, no falls) spent a minute and a half at one jump it had made twice already. The plan for it was no longer in the cache and the search on the spot is not the one that had found it. No fall, it got there in the end, but slower than the first go.

**Tools added** (`harness/`, paths as on the test machine): `restart.sh` (a fresh copy of the routes and a new client), `collect.sh` (whole-Lab runs, results and logs kept per run), `drive.py through A B` (one `#goto`), `CAM_YAW=140` (the camera turned away), `rp.sh` (one jump replayed offline from a jump trace's first line, `PilotReplay`), `sc.sh` (the scorecard with exact aim). `CubeDebug` (offline, on a level's blocks from a recording) can play a stretch of a recording's own keys through the bot's physics side by side with what the game did (`CUBE_KEYS`), and search one leg from an exact spot (`CUBE_LEG`). Debug output, all off unless the environment variable is set: `SOPRANO_SPRINT_LOG` (every tick's sprint decision), `SOPRANO_HOP_LOG` (hop chains), `SOPRANO_NEO_LOG` (background searches, the executor's rewinds), `SOPRANO_ASTAR_NODE=x,y,z` (every move A* gets out of one block), `SOPRANO_GUIDE_LOG` (which recording is being followed), `TUNGSTEN_SIM_DEBUG`.

Not done for this version: a screen recording from your own game (upstream asks for one on a pull request that changes what the bot does in game).

## What was new in bot v20 (same course, v8)

Everything below was run in a real 26.3 client (the harness in `harness/`, see the end of this section), against v18 in the same world with the same learned routes, not just in the sim.

- **Ladder tops (23).** A ladder to catch is aimed at the open part of its cell, off the ladder's strip. Aimed at the middle, a jump coming in from the side clipped the strip's edge before it was in the cell and slid down it. And coming down on top of the ladder it was going for counts: it sneaks so it can't slide off the strip, and goes on from there.
- **The wall's head (Decorations, 21).** Walking off the sliver of a higher block onto the block it's jumping from (the wall next to the head) isn't the jump any more. It was taken for a jump that came down in the wrong place. In the sim that jump goes from 3/12 to 11/12 runs landed. In game it was already fine.
- **Reaching the goal and being sent back** (finishing a level, or a checkpoint teleport) isn't learned as "this block puts you back". It had made the paths keep off the goal's own gold pad, standing still for 100 s.
- **No "may I collect some blocks?" on a parkour course.** Hell asked for 22 blocks after checkpoint 4.
- **The jump trace.** When a jump goes wrong, the last 48 ticks of it (where, how fast, what was pressed) go to the game's output log, as `[jump trace]`.

**Later in v20: water, and learning from a miss.**
- **Jumps out of water stay in the normal pose.** In water the bot sprinted, which put it in the swimming pose; the jump out can't be worked out in that pose, so it was given up and the bot sank out of the bottom of the hanging block. Water blocks (25), 8 runs: 8 with no falls (before: 4 of 6, v18 1 of 4).
- **Before jumping out of water it checks the jump lands from where it really is**, and treads water until it does. A jump that never lands from there is dropped and the course's own way taken instead.
- **A missed jump counts against it from the first miss** (it took two), so after one fall it takes another way about as good.
- Tried and taken out again, because more runs showed them making things worse: holding a caught ladder against the sideways slide (up to 44 falls a run on Ladder tops), braking in the grip itself, and waiting for jumps still being worked out instead of wandering (Neos took 96 s).

**Where it stands (in game, a fresh copy of your routes each go):** the whole Lab once, 2 falls in all (one in Triple neos, one in the CubeCraft section). Ladder tops 5 of 6 runs clean, Combo 3 of 4, the finale clean in the course run and in 2 of 3 on its own (the other had 5 falls). The first run of a section is the one most likely to fall: after a miss the bot avoids that jump, and your game keeps what it learns.

The recorded levels can't all be done without falls. Desert's next jump, off a log post past a taller post, is one you made with a hop on the post first and then cleared the tall post by about 1/100 of a block (the bot's physics replays your recording to the thousandth). That's beyond what the bot's aim can do reliably. Hell's and Chess (harder)'s sticking points haven't been looked into this way yet.

**How v20 did, in game:**

| | v18 | v20 |
|---|---|---|
| Ladder tops (23), from its checkpoint | 2 of 6 runs clean; the others 1, 18, 8 and 7 falls (46 to 147 s) | 4 of 6 clean (about 9 s); the others 1 and 2 falls. Earlier builds of the same fix: 5 of 6 and 7 of 8 |
| The whole Lab, each section once from its checkpoint | 643 s, 3 falls | 676 s, 5 falls |
| Water blocks (25), 4 runs | 60 s / 9 falls, 19 / 2, 10 / 0, 60 / 9 | (in the whole-Lab run: 43 s, 4 falls) |
| Neos (4), 4 runs | all clean, 8 to 12 s | all clean, 8 to 10 s |

The whole-Lab runs are one go each and the same few sections swing a lot from go to go on both builds: Neo chains (16) took 142 s on v18 and 239 s on v20 with no falls (it walks a learned trail as far as it goes, finds nothing nearer, wanders off and comes back, over and over until a background jump is ready), Water blocks (25) and the CubeCraft section (20) fall a few times on both. Sections 15 and 17 went better on v20 (23 s and 12 s, no falls, against 60 s and 50 s with a fall each), but one go each isn't enough to call that.

The recorded levels, `#goto` the finish, 10 minutes a go (on the build that still had the backed-out changes below in, and not run on v18 for comparison): Aqua done in 36 s, 0 falls. Endurance done, all 43 checkpoints, 422 s, 1 fall. Hell gets to checkpoint 4 of 8, Desert 3 of 8, Chess (harder) doesn't get past the start: no change there. Desert's next bit is getting out of a water block onto a block one up and one across (it doesn't come up high enough), Hell's is the jump round the post at 1443 37 1165.

Tried and backed out, because the whole-Lab runs were worse with them in: braking against the slide while holding a ladder, never letting the walk to the take-off spot step off an edge, and ending the swimming pose in water by dropping the sprint.

**The harness** (`harness/`): `client.sh` starts the dev client on a virtual display (Xvfb, with Mesa's GL and lavapipe's Vulkan) and goes straight into a world, and `drive.py` plays it through chat the way a player would: `section N` from checkpoint N to the next, `course 0 25` all of them, `level hell` one of the recorded levels. It reads the results from the Lab's own chat lines. `REPO=<another checkout> client.sh` runs an older build in the same game folder, which is how v18 was run here.

## What was new in bot v19 (same course, v8)

**Soprano 1.1.7 underneath.** Main Soprano's 1.1.7 and 1.1.8 nightlies are merged in: the new settings page (Parkour sits next to Movement), the command bar, the food offer, the walk back onto a ledge when sneak is left hanging off it, upstream Baritone's fixes and the faster search. Plain chat no longer runs commands, start them with `#`. The jar is `soprano-standalone-fabric-1.1.7.jar` now, so take the 1.1.6 one out of mods.

Kept for parkour:
- Main Soprano now sinks out of a water block it keeps failing to swim out of. Not out of one hanging in the air: under a parkour map's water block that's a fall.
- The updater looks at this fork's releases, not Soprano's, so it can't swap the parkour build for plain Soprano.
- Main Soprano now skips jump moves that are turned off before searching. It checks the same settings the neo, momentum and climb jumps check, and never skips the Tungsten ones.

**How v19 did in the sim** (scorecard before and after the merge): with Tungsten on, every section plans the same path and lands the same number of runs as v18. With Tungsten off, the ladder climbs in sections 10 and 26 no longer plan: main Soprano won't take a climb grab when a miss falls into nothing, which on a floating course it always does. Tungsten plans those climbs anyway. Section 25 doesn't plan from its checkpoint in the sim, before or after: in game the v18 swim to the middle of the block does it. Not yet run in the real game.

## What was new in bot v18 (same course, v8)

**No more giving up at the edge of the water.** In a lone water block (the CubeCraft kind), the bot found no way on from the edge of the block but did from the middle. After its retries ran out it stopped looking for good. Four things fixed it:
- **Jumps out of a water block are tried from more places**: the middle, the edge on the way out, and the other edges, from the bottom of the block and from near its top. They used to be tried from the middle only. A real fall into the water never ends up in the middle, and some of the way on from the Lab's section 25 blocks (1766 165 995 and 1768 162 995) wasn't found from there at all.
- **Sinking out of the bottom of the block counts as still being in it.** The bot used to plan from the air under the block, where every way on is a fall.
- **When it's in water and nothing turns up**, it swims to the middle of the block (holding jump, so it doesn't sink out) and looks again. This is what you were doing by hand. It does this up to 30 times before the usual give up.
- **The jump net no longer skips jumps out of water.** It learned on jumps from standing.

**Tests.** JumpPilotTest and ChainTest work again. They had been failing on settings that aren't there outside the game, which JumpPolicy.safeFall and the v16 lag meter both read. Run the tungsten tests one class at a time: a class that sets up the game's registries and one that doesn't can't share a JVM (that's older than this).

**How v18 did:**

| | result |
|---|---|
| Lab 25 Water blocks, put in at the edge of each water block (1764, 1765, 1766, 1768) | way found and section done every time, 6 to 9 s, 0 falls. Before: no way from 1766 or 1768 even from the middle, and from the 1764 edge it stopped at the 1766 one |
| Lab 25 from its checkpoint | 10.3 s, 0 falls (the full run before: 21.7 s, 2 falls) |
| Aqua, Candy | 41 s / 0 falls, 23 s / 0 |
| Desert | checkpoint 3 of 8, as before (stuck on dry jumps after it, not the water) |

## What was new in bot v17 (course v8: section 15 has a new jump, everything after it is 21 blocks further east)

**The triple neo from right behind the wall.** You were right, it's possible in vanilla. It takes momentum: no run up from standing gets round a wall three thick from behind, but a run of bunny hops does. The bot (`RunNeo`, `allowRunningNeos`, on with `allowNeos`) does it the way you described:
- it hops along the runway, out towards its open side edge, every touchdown straight back up, so each hop keeps the jump's push on top of the speed the last flight carried;
- the hops are timed (where it starts on the runway, and how many ticks it runs before the first hop) so the last one comes down right at the end, the box just out past the wall's side, and it jumps straight off the very edge;
- in the air it presses into the side of the wall, which costs nothing and holds the line exactly on the wall's edge, and once past the end it turns in onto the block.

The margins are small. Each tick the bot rolls the rest of the run out in the sim for a handful of choices (how close to the wall's side line the last touchdown goes, how hard it turns out on that tick, and in the air how hard it presses and when it turns in) and plays the best. It plans the start in about a second and a half on a background thread.

In the sim with the aim wobbling the way LookBehavior wobbles it, it lands 20 out of 20 off a 12 to 14 block runway, but only 8 out of 20 off 10 or 11. So it's only offered with 12 or more blocks of runway behind the takeoff, a wall three thick, and the landing on the line.

**Course v8:** section 15 (Triple neos) now ends with one from behind: a fourteen block runway (13 behind the takeoff block), in line with a wall three thick, the open side to the south. Every checkpoint from 16 on moved 21 blocks east (the table below has the new ones). Rebuild with `/function parkourlab:build`. I dropped the bot's own trails from routes.json that went through the part that moved.

**Fewer wrong floors.** With no remembered way to follow, the planner kept the floors of the last trail it had followed for anything within 128 blocks, even when that trail was only one of its own runs. After a run of section 15, the Sky tower's purpur blocks 60 blocks back weren't somewhere it would land, and the full run stopped there. Now only a recording's floors carry over like that, and only within 64 blocks.

**How v17 did:**

| | result |
|---|---|
| Lab 15 Triple neos (with the new one) | 5 of 5: 21 to 33 s, 0 falls |
| Lab, the whole course from one `#goto` | done, 567 s, 6 falls. Section 11 (ladder neos, 162 s, 3 falls) is still the slowest. 16 neo chains took 77 s. Two falls were on section 25's water blocks |
| Unit test (RunNeoTest) | 20 of 20 landed off a 13 block runway, aim wobbling |

## What was new in bot v16 (same course, v7)

**Search speed and lag**

- **The jump searches don't re-read the world every time they're asked.** A* asked for a background jump search's answer with a hash of every block round the jump, and that hashing was most of what A* spent its time on. Now each chunk has a change counter (bumped when it loads, unloads or a block in it changes), and an answer is good while its chunks' counters are the same. A* went from about 9 to between 50 and 500 nodes a second on the levels.
- **A background search the player has left behind is called off.** One round a wall 400 blocks back ran for 18 seconds while the neo the path was waiting on sat behind it. Searches more than 48 blocks from the player stop part way now.
- **A full search queue isn't copied into.** A job that would only be thrown out again doesn't take a copy of the blocks round it.
- **Up to three search threads** on a machine with the cores for it (one on a small one).
- **The game thread does less each tick:**
  - the chunk table is copied only when a chunk loads or unloads, not every tick;
  - the planner's settings are built once a second;
  - a jump's cost is worked out again once a second, not every tick;
  - the remembered route is put together on the search thread, not the game's;
  - routes.json is written on a thread of its own;
  - the game thread no longer waits on a search that's reading the routes.
  
  On Candy, ticks where the bot took more than 10 ms went from 56 to 7.
- **`lagLogMs`** (off by default): any tick where the bot spends more than that many ms on the game thread is logged with the parts that took the time.

**Fewer stupid falls**

- **Every fall is logged with what the bot was doing**: the movements of the last two seconds, on the ground or in the air, and whether it stepped off on purpose because there was no way on. Look for `[fall]` in the log (in chat too with `chatDebug`).
- **Recordings are never forgotten.** With more than 64 trails the oldest went, and the recordings are the oldest. After a few dozen of its own runs the bot had forgotten six levels' recordings, and Desert didn't get off its start. Now only the bot's own runs get dropped.
- **Dead ends.** Where the bot had to step off to be put back, no remembered way through there is followed again that session. This is what was happening with the stair jump on Chess (harder) when you weren't standing on the black wool. From anywhere else on stop 2, the recording's way went down onto the floor under the course, where you'd fallen. The bot stood there, was put back, and went there again.
- **One block ladders caught mid fall** (Hell, over the lava): the bot holds sneak until the ladder has stopped it. It used to slide out of the bottom of the ladder, three times in a row.
- **A jump that went a tick early** carries on with the plan from where it's got to, instead of dropping the plan in mid air (Hell's drop over the lava).
- **Into a hanging water column** (Desert): in the column is landed. It used to bob at the top for two minutes waiting to be done.

**Free cam**

- `#freecam` (or `#spectate`), the **F6** key (`freecamKey`), or the **Free cam** button in the gui's status strip.
- Fly with WASD, space and shift; sprint to go faster; scroll to set the speed. The bot keeps playing.
- It follows the bot by default: `#freecam follow` leaves it where it is instead.
- The same again turns it off. Dying or leaving the world turns it off too.

**Triple neos.** (Wrong, see v17: I said a level triple neo from behind wasn't possible. It is, off a run of bunny hops, which the search from a running start never tried.)

**How v16 did** (`#goto` the finish from the start, a fresh client each set of runs):

| | result |
|---|---|
| Chess | done: 45 s / 0 falls, 112 s / 1, 120 s / 0 (v15: 161 s / 1) |
| Aqua | done: 42 s / 0, 38 s / 0 (v15: 40 s) |
| Candy | done: 24 s / 0, twice; 27 s with the release jar |
| Hell | done: 128 s / 1, 161 s / 3, 330 s / 6 (v15: 196 s / 2) |
| Chess (hard) | done: 101 s / 1 fall (v15: 125 s / 1) |
| Chess (harder) | done: 445 s, 3 falls, all three stepping off on purpose. Another run got to stop 8 in the 10 minutes. Stops 7 to 8 (the ladder round the tower) are still the slow bit, 1 to 2.5 minutes |
| Endurance | checkpoint 38 of 43 in the 10 minutes, 17 falls (mostly coming down off a landing) |
| Desert | checkpoint 3 of 8. Past the water columns now, then stuck before 4 |
| Dam | checkpoint 6 in 268 s (v15: 179 to 194 s) |
| Lab 4 Neos / 17 Combo / 16 Neo chains | 10 s / 0, 14 s / 0 (v5: 85 s / 3), 98 to 178 s |

## What was new in bot v15 (same course, v7)

- **Chess (harder) all the way**, with your recording of the gap after stop 2 (`chh-gap`): the bot runs off the black wool, clips the corner of the quartz and hops straight on onto the stair, the way you did.
- **A recording of just the hard bit joins onto the level's.** A trail that stops short (yours from stop 2 to stop 4) is followed and then the way goes on along whichever trail crosses it and gets to the finish (the level's own recording, past where you flew). Up to three trails in a row. The ones learned from recordings go first; the bot's own runs only when no learned way gets there.
- **Flying over a gap isn't a way.** Learning a recording, a flight (in the air and not coming down the way anything thrown does) across more than 4 blocks to somewhere new ends the trail there; what's after it is a trail of its own. Flying back up to where you were after a miss is the same as before.
- **Hop chains by way of a block on the way**: the first jump at the bit of that block nearest the landing, the hop off it at the landing (it's how you did the stair). And onto a stair's low step counts as landing on the stair. The plan has to make it with the aim off half a degree and a hair slower in the air than the sim (the game is).
- **Leaps up two along a trail** (onto the stair's low step and up it), and onto the trail's own cells whatever they're on.
- **The quick tries first.** A leap's hop chains (a fraction of a second) for everything waiting, before any leap's full search (seconds each). Your stair hop was found 8 minutes late behind the searches round wherever the bot had wandered.
- **Stepping off to be put back, with nothing to drop off near**: on the edge of a block that puts you back (Dam's glass, the middle of us over the gap), onto the middle of it.
- TrailCheck loads every trail in the routes file, stands the player at the start (the search queue's order is the game's), and takes `TRAIL_ATTEMPTS`.

**How v15 did** (`#goto` the finish from the start):

| | runs | result |
|---|---|---|
| Chess | 1 | done, 161 s, 1 fall |
| Aqua | 1 | done, 40 s, 0 falls |
| Candy | 1 | done, 25 s, 0 falls |
| Hell | 1 | done, 196 s, 2 falls |
| Chess (hard) | 1 | done, 125 s, 1 fall |
| Chess (harder) | 2 | **done once**, 427 s, 3 falls (the gap at 26 s). The other got past the gap at once and to stop 8 in 272 s, then didn't make stop 9 in the 15 minutes (the done one took 4 minutes there too): that's the next one to look at |
| Dam | 2 | checkpoint 6 in 179-194 s. Your recording of the ladder under the fence is in, but the way past the fence (on top of it, back down into the ladder, edging along it) is more than the planner puts together yet |

## What was new in bot v14 (same course, v7; the level data pack's checkpoints moved)

- **Chess (hard) all the way.** The corner jump after stop 4 (a run off the overhang onto the corner of the black wool) is a hop chain now, and then the ladder tops: the bot hops into the one-block ladder over the gap, climbs it, and goes along the tops of the ladders the way you did.
- **Into a ladder next door.** A hop into the ladder next to us with nothing under it, where the trail went (no grid move gets onto a ladder without standing at the foot of it).
- **Off the top of a ladder.** A ladder's top is a plate a sixteenth or three thick along the wall. Jumps from one are planned from where you can really stand on it (half a player from the wall, not inside it), the full search is asked about the ones somebody made, the climb finishes standing on the plate before the jump goes, and the climb up a ladder allows for the way we were already going (a ladder caught moving along the wall slid on out of its column onto the next one). No grid "ascend" off a ladder onto the top of the next one: it aims at the middle of the cell and misses the plate.
- **The jump off the block we're standing on comes first.** The background searches went leaps first, wherever they were along the level; on Chess (hard) the one jump off the checkpoint waited four minutes behind leaps 10 to 30 blocks on. Now: from where we stand, then leaps near us, then the rest by how far.
- **A minute without getting anywhere, on a course that puts you back, and it steps off.** Short paths a few blocks and back kept the "no path" count from ever getting to the step off (Chess (harder): the snow under the tower, above where a fall puts you back).
- **Lab data pack: checkpoints on top of a ladder** put you on the ladder's plate, not in the middle of the cell (you slid down it and out of the bottom). Chess (hard) stop 5, Dam stops 1 and 5.

**How v14 did**:

| | runs | result |
|---|---|---|
| Chess | 1 | done, 121 s, 0 falls |
| Aqua | 1 | done, 40 s, 0 falls |
| Candy | 1 | done, 24 s, 0 falls |
| Hell | 1 | done, 150 s, 1 fall |
| Chess (hard) | 4 | **done all**: 482 s (42 falls), 514 s (39), 450 s (5), 213 s (1), 178 s (1) as the fixes went in |
| Dam | 1 | checkpoint 6 in 238 s (v13: 132 s). Next is still the ladder under the fence, the bit you flew |
| Chess (harder) | 1 | checkpoint 2 in 46 s. After it is the 4 block gap up onto the stair that you flew over in the recording ("too hard"): no jump the sim knows makes it from a 2 block run up, so there's nothing to follow. A recording of someone doing it would be |
| Desert | - | not rerun (no changes there) |

## What was new in bot v13 (same course, v7, plus Chess (hard) and Dam)

- **The course is what your recording stood on.** On a level where everything but the course puts you back (Dam's glass, the wooden pillar on Chess (hard), Desert's sand), the blocks a learned recording went over are the course. The planner won't land anywhere else. A block the recording only touched once or twice, with hundreds more of it all round (the glass under the odd cell of a practice mode recording), doesn't count. Trails from `#routes learn` are marked as learned in `routes.json` (`"learned"`), and those are the ones it goes by.
- **No jump plan that touches down on the wrong thing on the way.** A searched plan that came down on the glass floor and hopped up onto the ladder from there was a reset in the game. Those are thrown out now, along with anything that comes down on a block FallFloor learned. Slime is fine.
- **Slime beside the line.** A bounce off slime a block to the side of the straight line (Dam's pillar to pillar) is a background search aimed over the slime.
- **Hop chains.** A run at a landing that hops again the moment it touches down on the way (Dam's pillar top, four down and seven across) goes further than any jump from standing. Also a run all the way to the edge with a back up first. Tried before the full search for trail leaps.
- **Trail jumps the rule can't do get the full search**, in the background (a hop up onto a wall top from a stair on Chess (hard)).
- **Stepping off to be put back.** When there's no way on at all, on a course that puts you back, the bot walks off the nearest edge and starts again from the checkpoint (up to 3 times a goal), instead of standing there.
- **The way we went before is dropped after it fails 3 times from a spot**, not after it's been asked 3 times. Planning ahead asks a dozen times a jump, and on Chess (harder) the trail was gone after the first two jumps.
- Smaller: leaps coming back towards us no longer jump the queue (the chess stall after stop 1), the slime under a bounce isn't learned as a reset block, the block a put back puts us on is only unlearned on the first landing, a learned floor never goes above the lowest point of the trail, trail jumps count a ladder a block under the cell.

**How v13 did** (`#goto` the finish from the start, 15 minutes each):

| | runs | result |
|---|---|---|
| Chess | 3 | done all, 119–139 s, 0 falls |
| Aqua | 4 | done all, 40–46 s, 0 falls |
| Candy | 4 | done all, 24 s, 0 falls |
| Hell | 4 | done 3 (183 s, 209 s, 434 s); the other stuck at 4 (the drop jump at 1447 37 1162) |
| Endurance | 1 | checkpoint 29 of 43 in the 15 minutes, still going |
| Desert | 2 | checkpoint 3 in 15 s, then the last water block |
| Chess (harder) | 1 | checkpoint 2 in 54 s (v12: 1) |
| Chess (hard) | 3 | checkpoint 4 in 48 s (v12: 3); the corner jump to the black wool after it is next |
| Dam | 2 | checkpoint 6 in 132 s (v12: 3). Next is the ladder under the fence and round the pillar, the one you flew |

## What was new in bot v12 (same course, v7)

- **Trail leaps run.** The executor's check of a path rejected every leap (it has no route guide); a leap's worked out plan is looked up without one now.
- **No pause in the middle of a jump.** Baritone pauses the keys while the next stretch is planned if that plan goes back over where we stand; in a jump's run up (a step back first) that threw the jump off its plan every time, over and over (Chess after stop 7, Hell after 4).
- **A jump that never lands is no jump.** Missed 4 times in the game and never landed: gone round, whatever the sim says (one along a wall on Endurance was tried 13 times).
- **Curved jumps under a block.** A jump on a trail with a block over the straight line at head height gets the aimed variants too, the way the player went round under the side of it (Endurance after stop 27).
- **Out of the side of the water.** Dropping out of a water block to a landing well under it: forward and jump, going up or sinking (before: kept to the column and only leaned on the way up, and sank out of the bottom).
- The routes file is written by hand (the release jar crashed saving it), and the background search results and ladder memo have caps.

**How v12 did** (`#goto` the finish from the start):

| | runs | result |
|---|---|---|
| Chess | 2 | done both, 142 s and 76 s |
| Aqua | 2 | done both, 40–45 s, 0 falls |
| Candy | 2 | done both, 24 s, 0 falls |
| Hell | 3 | done 2 of 3 (93 s and 236 s); the other stuck at 4 |
| Endurance | 1 | checkpoint 36 of 43 (20 minutes) |
| Desert | 1 | checkpoint 3: through the swim, not yet off the last water block onto the post |
| Chess (harder) | 1 | not past 1 |

## What's new in bot v11 (same course, v7)

- **It learns the way from your recordings.** `#routes learn <recording>` reads a `#record` recording from `.minecraft/baritone/recordings` and lays down the way you went as trails, just as if the bot had watched you play. Play a level once with `#record`, learn it, and the next `#goto` follows your way. Add `dx dy dz` to move it (for a map rebuilt somewhere else, like Parkour Lab's levels: see below).
  - Falls you were put back from are cut out. So are misses you flew back up from (landing on or next to where you'd been is a way back there), and anything you flew up to by accident and came back down from. A fall down to a lower part of the course that you then flew back up from keeps the way between.
  - Swimming and climbing are on the trail too (your recording's own blocks say where the water and the ladders were), so a swim up hanging water or a ladder climb isn't a gap.
- **Leaps along the way.** From a block on a trail to one up to 6 cells on along it, further than any single jump the planner asks about, in one go by the full search, in the background. That covers a chain like running off the edge of one block into the next jump with the speed carried.
- **Touchy jumps as a last resort.** A jump that only lands on the very edge, or only with the aim spot on, was left out; now it's taken (at three times the cost) when nothing else gets there. Jumps on a trail that the planner skipped behind a wall (bars, posts in between) get tried too.
- **It treads water.** In water with somewhere to go and no plan yet, it holds jump instead of sinking out of a hanging water block onto the floor under it, and the bob doesn't restart its search every tick.
- **It doesn't give up.** A `#goto` that finds nothing looks again, up to `noPathRetries` times (10) a couple of seconds apart, instead of stopping.
- **Restarting a level, a fall that sends you flying back up** (Endurance): the trail keeps the climb.

**How v11 did** (`#goto` the finish, 10 minutes a go, trails learned from the seven recordings):

| | v10 | v11 |
|---|---|---|
| Chess | done, 145 s (v9) | done, 46 s, 0 falls (78 s with no trails) |
| Aqua | done with a trail, 78 s | done, 38–39 s, 0 falls |
| Candy | done, 30 s | done, 24 s, 0 falls |
| Endurance | not past the start (v9) | checkpoint 18–27 of 43 |
| Desert | checkpoint 3 | checkpoint 3 (in 25 s), through the swim to the last water block |
| Hell | checkpoint 2 | checkpoint 3–4 |
| Chess (harder) | checkpoint 1 | checkpoint 1, some runs |

Still to do: Hell after 4 (a run round a fence post on a one block pillar, a jump to the next and off its far edge with the speed carried, five blocks down: the full search doesn't find the run round the post yet), Desert after the swim (post to post, four and a bit across), the rest of Endurance, and Chess (harder)'s stair (you flew that one, so there's no way to copy) and its fence and wall jumps.

Levels: checkpoints on a fence or wall post put you back on top of the post now (they put you inside it, where nothing can plan), and one recorded standing on the edge of a block (Hell's 4) puts you on the block, not over the lava next to it.

To teach the Lab's levels from the recordings (the levels are moved from where CubeCraft has them):

```
#routes learn chess -4970 0 1166
#routes learn chessharder -4852 0 -811
#routes learn aqua 246 0 1195
#routes learn desert -654 0 1119
#routes learn hell -1554 0 1186
#routes learn endurance -3465 0 1115
#routes learn candy -14344 0 1183
```

(the recordings go in `.minecraft/baritone/recordings`, as .zip or folders). On CubeCraft itself there's nothing to move: `#routes learn <name>` as it is.

## What's new in bot v10 (same course, v7)

- **It remembers the way.** Every block you stand on goes onto a trail, whether the bot's walking or you are, with loops and the bits before a fall left out. The trails are saved with the world's other Soprano data, so they're still there next session. A `#goto` towards somewhere a trail goes past follows it. When it can't see all the way, it goes as far along the trail as it can (not as near the finish as the crow flies, which on a winding level is the wrong way). A trail that never got to the finish still gets it as far as last time, and it carries on from there.
  - So on a level that winds, it learns: the first go (or a go checkpoint by checkpoint, or you playing it once) teaches it, the next `#goto` follows. Aqua: stuck at checkpoint 3 or 4 before; after one go checkpoint by checkpoint, a `#goto` from the start finished in 74 s with 0 falls.
  - A trail that keeps not working from some spot (its next jump fails, or it went into a dead end) stops being followed from there after three tries, for that `#goto`.
  - Restarting a level keeps the trail (a teleport after standing still is a restart; one straight after a fall, or the moment you step on something, is a put back, and the bit after the checkpoint goes).
  - `#routes` says how many trails it has for this world, `#routes forget` wipes them. The setting is `useRouteMemory`.
- **It remembers which jumps keep missing** in the game, and goes round them when there's another way.
- **The jump net.** A small net (NNUE-shaped: a wide sparse first layer over the blocks round a jump, then two small ones) that guesses whether the sim will make a jump. It learns from every jump the sim works out as the bot plays, and keeps what it's learned in `baritone/jumpnet.bin`. With `#set useJumpNet true` the planner skips the sim for jumps the net is sure won't work. Trained on the Lab and four of the levels and tested on Hell, which it had never seen: it skips about a fifth of the hopeless jumps and loses about 1 in 1000 of the good ones. The one to use (trained on the Lab and all seven levels: about a quarter skipped, 0.16% lost on jumps held back from training) comes separately, as it's trained on CubeCraft's maps: copy it to `.minecraft/baritone/jumpnet.bin`. Off by default for now; `learnJumpNet` (on) keeps it learning either way.
- **No more back and forth.** On a course that heads away from the finish first (Aqua's start), the bot could jump out to the far heads and straight back, over and over: from out there, the best part path was back where it came from. A part path doesn't end where the bot has just been (on the way to this goal: where the last go went is the way, this time) any more.
- **Restarting a level isn't a fall.** Starting a level over while standing on some block made it think that block resets you.

**How v10 did** (`#goto` the finish, 9 minutes a go):

| | v9 | v10, first go | v10, with a trail |
|---|---|---|---|
| Aqua | checkpoint 3 or 4 | checkpoint 5 of 8 (the start's heads in 17 s, not stuck) | done, 78 s, 0 falls |
| Hell | checkpoint 2 | | checkpoint 2 (the trail only went that far) |
| Chess (harder) | not past the start | | checkpoint 1 |

Where it helps most: a level that's been done once, by you or by the bot a checkpoint at a time. Where it doesn't yet: Aqua's second half heads away from the finish (east, then back west); the first go heads straight for the finish, under it, and finds the way round only after a lot of falls.

## What's new in v7

### The course
- **Five new sections, before the finale** (now section 26), made of the things the bot found hard on the CubeCraft levels:
  - **21 Decorations:** flower pots and heads on fence posts, pot to pot up and down, a floating head, a head on a wall, a torch and a lantern on posts, a candle.
  - **22 Pillars:** one block pillars over lava with a fence post two high in the middle of each. The strip of top beside the post is all there is to stand on: hop onto it, walk round the post, jump off the far side. Then up onto a head on a post, and onto a lone iron bar.
  - **23 Ladder tops:** single ladders hanging in the air, stood on (the top edge of a ladder holds you), and two caught in mid air and climbed onto.
  - **24 Soul sand:** soul sand slows you to under half speed and sits a little low. Onto it, a slow run up along it and across a gap, soul sand to soul sand, up onto it, off it diagonally and one down.
  - **25 Water blocks:** single water blocks hanging in the air, like the desert level's water bit. There's no jumping out of the top of one (in water the jump key only swims up), so the way on is a block you can drop into, or one two higher that the top of you reaches into as you swim up out of this one. Into a column two high, down into another, up two and up two again, down into one more, and out of its side down onto a block.
- **The CubeCraft levels** (see "The levels" below), built by the same `/function parkourlab:build`.
- **Lava is a fall**, on the Lab and the levels: you get fire resistance, and touching lava puts you back on your checkpoint.
- **No fall damage** (the pack sets the `fall_damage` game rule off when it loads): like on CubeCraft, a fall only ever puts you back. A long fall during a level used to kill the bot outright.
- **Checkpoints count on every level.** A level's checkpoint markers could miss their numbers when the level was built, and then none of that level's checkpoints ever counted (and a fall put you back at a random one). They go by the markers' own tags now.
- **Water and lava stay put**, like on CubeCraft. A water block hanging in the air would run down, and the Hell level's lava falls would spread over the course (they did, in the last world: lava ended up across the first jumps). Starting a level, or the Lab, or teleporting to a checkpoint now clears whatever has run out of the sources.

### The bot
- **Standing on the rim of a pillar.** A block with a fence post on it leaves a strip of its top either side of the post. The planner now knows those strips as places to stand: land on one, walk round the post to another side, jump off. The Hell level is full of them.
- **Off-centre floors.** The top of a ladder is a thin plate along one side of its block; a head on a wall only covers half of it. The bot used to aim at the middle of the block, which is thin air. Now it aims its landings at the bit that's there, takes off from there, and settles there before the next jump.
- **Pots and heads on posts.** The fence post under a flower pot or a head is the real floor, half a block up into the pot's block. The planner looked for the floor in the wrong place and found none, so it never planned jumps off them.
- **Jumps that carry speed through a small floor.** On a pot, a post or a head there's no room to run up, and some of the jumps on the levels only work by jumping again the moment you land, keeping the speed of the jump before. The planner now plans those (only when the jump before comes in the right way), and the bot doesn't stop on the small floor between them.
- **A run up on a post.** Backing off to the far edge of a post or a single block before the jump: a little more speed, a little further.
- **Steps to the block next door.** Up onto the wall next to you, onto bars, onto a ladder's top: the plain moves won't stand on those, and the jumps used to start two blocks out. Now they do next door too, in buckets of their own so they don't crowd out the longer jumps.
- **Heights by the real floor.** A pot on a fence two up is only a block up really, a stair's low step only half a block. The planner judged how far a jump can go by the cells, and threw out jumps it can make.
- **Water blocks hanging in the air.** The desert level has a few, a ladder of them. The bot drops or jumps into one, swims up the middle of it, leans over towards the next one as it comes out of the top, and catches the next one with its head two blocks up, or falls into one lower down. The sim swims the way the game does: slowed by the water, and no jump out of the top (in water the jump key only swims up, which is what makes the desert's water ladder work the way it does).
- **Learning fail blocks you walk onto.** The desert's sand puts you back the moment you step on it, with no fall at all, so the bot never learned it. It does now: put back to somewhere it's already been, straight after standing on a block, means that block (at that height or lower) is off limits round there.
- **Jobs in the background take turns.** Near the start of the hell level there are a lot of hopeless searches (round a wall to somewhere you can't get to). Each takes seconds, and they all sat in front of the one the path needed. Now a landing that keeps coming up with nothing goes to the back of the queue.
- **"Still being worked out" isn't a dead end.** When there's no path to the goal yet, the bot won't set off down to a spot it can't get back up from. A spot whose next jumps were still being worked out in the background used to count as one of those; it doesn't now.
- **Exploring when stuck.** A course that goes the other way first (the hell level's start goes round a lava pit away from the finish) used to leave the bot standing at the start: nothing it could reach was any nearer the goal. Now, stuck in one spot, it searches longer, and then goes somewhere new on the edge of what the search has seen, never back to where it's been. And it only drops below where it started when the search can see a way back up, or when it has been stuck at the same spot a few times.
- **No more frozen planner.** A search could spend minutes on one spot (the rule's round-a-wall jumps from every post on a walled map). The jumps now get at most 8 s of a search.
- **Falls don't end the #goto.** Planning from mid air (falling off a jump, before the server puts you back) found nothing and gave up for good. Now it waits to land and tries again.
- **Candles.** Standing on one is half a block lower than on a pot; the planner thought there was no floor there, and a "move down" into the candle's cell kept the bot stuck.
- **Small landings with a steady aim.** A jump that only lands with the aim within a degree of right (a wall's post, a pot) used to be thrown out; the bot's aim wobbles round the right line rather than sitting off it. Those are planned now, a bit dearer than the rest.

## The levels

`/function parkourlab:levels` lists them; click one, or `/function parkourlab:level/<name>`. `/function parkourlab:marathon` runs the Lab and then every level, one after the other. Each level has its own checkpoints, falls and finish message, and the same rules as on the server: fall to its floor, touch its fail blocks (the desert's sand) or touch lava, and you're back at the last checkpoint.

| Level | Start with | Then |
|---|---|---|
| Chess | `/function parkourlab:level/chess` | `#goto 1009 64 1126` |
| Chess (harder) | `/function parkourlab:level/chessharder` | `#goto 1121 56 1228` |
| Aqua | `/function parkourlab:level/aqua` | `#goto 1230 37 1143` |
| Desert | `/function parkourlab:level/desert` | `#goto 1346 36 1124` |
| Hell | `/function parkourlab:level/hell` | `#goto 1445 39 1135` |
| Endurance | `/function parkourlab:level/endurance` | `#goto 1558 118 1124` |
| Candy | `/function parkourlab:level/candy` | `#goto 1647 34 1212` |
| Chess (hard), Dam | `chesshard`, `dam` | the finish it prints |
| Desert 2 | `/function parkourlab:level/desert2` | `#goto 1239 36 1292` |
| Endurance 2 | `/function parkourlab:level/endurance2` | `#goto 1335 86 1331` |
| Snow | `/function parkourlab:level/snow` | `#goto 1464 37 1339` |
| Aqua 3 (the water part) | `/function parkourlab:level/aqua3water` | `#goto 1577 36 1342` |
| Wheat | `/function parkourlab:level/wheat` | `#goto 1693 40 1323` |
| River | `/function parkourlab:level/river` | `#goto 1035 92 1569` |

(Every level prints its finish in chat when it starts.) The bot goes by the way you went in the recording: `#routes learn <recording> <dx> 0 <dz>` once per level, with the level's offset in the Lab, then `#routes save`.

**Bot settings for the levels:** CubeCraft has no fall damage, so let the bot drop further: `#set maxFallHeightNoWater 8`. Leave `learnFallFloor` on: when the server puts you back after a fall, the bot learns how low is too low (and which blocks reset you) and keeps its paths above that.

The levels aren't in this repo: they're CubeCraft's maps. To build them, put your recordings' course files and a levels.json in a folder and run `gen.py out --levels <folder>` (see levels.py).

## What was new in bot v8 (course v6)

- **No more jumping off with no way back up.** When there's no path all the way to the goal yet, the bot sets off on the best part of one. That part could be a drop onto the ground under the course, sure it would find a way back up later. On a parkour map there isn't one. Now a part-path can't end more than 2 blocks below both where it starts and the goal. It waits for the jumps it's still working out, and only goes lower if it's been stuck in the same spot twice and there's nothing left to work out. On the candy level it now stays up on the course from the start. The setting is `partialPathMaxDrop` (`-1` turns it off).
- **Less freezing, faster planning.** Measured on the fence and wall sections in the real game, with a profiler, before and after:
  - GC pauses over 50 ms: 14 → 0 (the longest went from 216 ms to 39 ms). Those pauses were the freezes.
  - Stairs and walls, on a cold start: 64 s → 26 s. No more "slow tick" warnings there (18 before).
  - The background planners make about half the garbage they did. Most of it was simulated players each carrying 3 KB of scratch space, boxed numbers in the rim-walk grids, and failure messages formatted that nobody read.
  - The jump sim looks each block's shape up once per tick, from a flat table, instead of working out a fence's or a wall's shape every time.
  - A quarter of the background searches' time went into one slow square-root function (`Math.hypot`). It's now a plain square root.
  - A* searches with Tungsten jumps: the finale is about 35% faster, and the other sections are about the same.

## What was new in course v6 (bot v7)

- **New section 20, CubeCraft.** The bits of the CubeCraft map the bot found hard, copied block for block from your recording (the stairs face the same way, the walls join the same way). The finale is now section 21.
  - **The wall bit:** off the black wool up onto the strip of quartz outside a ring of diorite walls, round the walls, along the far side and off the end onto a lone stair.
  - **The wall neo:** off the top of a wall, round a wall post, onto a block.
  - **The stair drop:** past a walled block across a 4 gap, onto a lone stair, then off it onto a stair two blocks down.
  - It's laid out so the only way through is the map's way. The first layout let the bot hop from the wall neo straight across onto the finale, then back along the run-in to skip the stair drop, so it got moved. One wall top from the map is left out: from it, the quartz past the neo is in reach.
- **Ledge chains (bot).** When the bot is stuck somewhere, it now also plans chains of short jumps and walks over strips of floor that aren't whole blocks: the rim outside a wall, a stair's half steps. It flies each chain in the sim before trusting it, plays one jump at a time and replans from wherever it actually landed. It only looks for these round spots where it got stuck, so they don't slow pathing down anywhere else.
- **Lone stairs (bot).** The plain parkour moves no longer land long jumps on a lone stair. They overshot and slid off the front.
- **The scorecard warms up a section at a time**, the way the bot meets them in game.

## What was new in bot v6 (same course as v5)

- **Walking along the edge of a block with a wall or fence on it.** The player is 0.6 wide and only needs a sliver of floor under them, so the strip of block outside a wall post is somewhere to walk. The bot now finds that walk in a few milliseconds: it maps where the player fits and has floor under them, takes the shortest way through that keeps off the edges, and then checks it holds up with the aim wobbling. It walks round walled and fenced platforms and round a pillar's corner instead of jumping round them like a neo. Before, it waited about 25 s for the background search.
- **Walk along the rim, stop, jump.** Where the landing is across a gap past the wall, it walks the rim to a spot with a clear jump, stops, and jumps from there.
- **Stairs and walls: 71 s down to 22 s** in the real game, with 0 falls.
- **Held on ladders.** If the next path isn't ready while the bot is on a ladder, it sneaks, which holds it in place. Before, it let go and slid off the bottom.
- **Less planning-ahead lag at the end of a path.** It retries every 8 ticks instead of every tick.
- **Recording (`#record`)**, Flashback style: see RECORDING.md.

## What was new in v5

- **Proper triple neos (section 15).** Round the end of a wall three blocks thick, onto a block at the same height. You take off from the side block (the block beside the wall's start) after a 7-block run-up along that side. That's how they're done in game: a standing start doesn't have the speed.
- **Stairs and walls (new section 9).** Lone stairs across 3 and 4 gaps, facing every way, with nothing past them to walk on. Also a stair one up, cobblestone walls across 3 gaps and one block up, jumps round the corner of a pillar (a block with a wall on top of it), and 2x2 platforms with a wall or fence two high on every block: the way past is round the rim outside the walls.
- **Bottom slabs** in the odd blocks section and the finale.
- **The finale (now section 21)** replaces the chess level. It's a bit of every section in one run with no checkpoints in between: straights, diagonals, ups and downs, a neo, a 4-blocker, a head hitter, slabs, fences, a ladder, ice, a slime bounce, a triple neo, a neo chain, slime to a ladder, the ice tunnel, and a ladder neo up to the finish.

## Setup (Minecraft 26.3)

**Easiest:** unzip `ParkourLab-world.zip` into your `.minecraft/saves` folder and open the "Parkour Lab" world. The course is already built and you spawn on the start pad. Cheats are on, and it's peaceful.

**Or in your own world:** drop `ParkourLab.zip` into the world's `datapacks` folder and run `/function parkourlab:build`. If you already have an older Parkour Lab world, replace its `datapacks/ParkourLab.zip` with this one, then `/reload` and `/function parkourlab:build`. The build clears the old course first. Don't stand in the course area while it builds: the blocks under you can vanish.

Then:

- `/function parkourlab:start` puts you on the start pad, starts the timer and gives you infinite saturation, so the bot can always sprint.
- `/function parkourlab:cp/<n>` jumps straight to checkpoint n (0 to 25).
- `/function parkourlab:stop` stops the timer. `/function parkourlab:clear` removes the course.

Every time you reach a checkpoint, chat shows that section's time and how many times you fell.

## Bot settings

```
#set allowParkour true
#set allowTungstenJumps true
#set allowNeos true
#set allowMomentumJumps true
#set allowClimbJumps true
#set allowBreak false
#set allowPlace false
#set chatDebug true
```

## Checkpoints

To test one section, teleport to its start checkpoint, then `#goto` the next one:

| # | Section | Start with | Then |
|---|---|---|---|
| 1 | Warm-up | `/function parkourlab:cp/0` | `#goto 1023 150 1000` |
| 2 | Diagonals | `/function parkourlab:cp/1` | `#goto 1046 150 1000` |
| 3 | Ups and downs | `/function parkourlab:cp/2` | `#goto 1071 148 1007` |
| 4 | Neos | `/function parkourlab:cp/3` | `#goto 1085 148 1007` |
| 5 | Four blockers | `/function parkourlab:cp/4` | `#goto 1136 148 1009` |
| 6 | Head hitters | `/function parkourlab:cp/5` | `#goto 1191 147 1014` |
| 7 | Odd blocks | `/function parkourlab:cp/6` | `#goto 1238 147 1015` |
| 8 | Fence run | `/function parkourlab:cp/7` | `#goto 1277 148 1016` |
| 9 | Stairs and walls | `/function parkourlab:cp/8` | `#goto 1346 149 1019` |
| 10 | Ladders | `/function parkourlab:cp/9` | `#goto 1365 153 1019` |
| 11 | Ladder neos | `/function parkourlab:cp/10` | `#goto 1390 155 1019` |
| 12 | Ice palace | `/function parkourlab:cp/11` | `#goto 1427 155 1021` |
| 13 | Sky tower | `/function parkourlab:cp/12` | `#goto 1439 161 1021` |
| 14 | Slime factory | `/function parkourlab:cp/13` | `#goto 1470 157 1021` |
| 15 | Triple neos (now with the one from behind) | `/function parkourlab:cp/14` | `#goto 1524 157 1021` |
| 16 | Neo chains | `/function parkourlab:cp/15` | `#goto 1549 157 1021` |
| 17 | Combo | `/function parkourlab:cp/16` | `#goto 1570 158 1021` |
| 18 | Slime to ladder | `/function parkourlab:cp/17` | `#goto 1597 158 1021` |
| 19 | Ice tunnel | `/function parkourlab:cp/18` | `#goto 1637 158 1021` |
| 20 | CubeCraft | `/function parkourlab:cp/19` | `#goto 1642 159 992` |
| 21 | Decorations (new) | `/function parkourlab:cp/20` | `#goto 1679 160 992` |
| 22 | Pillars (new) | `/function parkourlab:cp/21` | `#goto 1705 160 992` |
| 23 | Ladder tops (new) | `/function parkourlab:cp/22` | `#goto 1727 162 994` |
| 24 | Soul sand (new) | `/function parkourlab:cp/23` | `#goto 1758 162 994` |
| 25 | Water blocks (new) | `/function parkourlab:cp/24` | `#goto 1774 159 994` |
| 26 | Finale | `/function parkourlab:cp/25` | `#goto 1890 163 992` |
| 27 | Triple neos in a row (new) | `/function parkourlab:cp/26` | `#goto 1954 163 992` |

Full run: `/function parkourlab:start`, then `#goto 1954 163 992`.

## What changed in the bot in v5

- **Triple neos off the side block.** The planner knows the neo that starts from the block beside the wall, not just the one from right behind it.
- **Round the corner of a pillar at any angle.** When a pillar or the end of a wall is right in front of the takeoff, the planner now works out a curve round its corner. It's a background search, like the other hard neos.
- **Round walled platforms.** The "is something in the way" check only looked at the corners of the player's box, so a thin wall or fence post in the middle of the line slipped between them. Now it checks the middle too, and the way round goes along the rim outside the walls.
- **No jumps that bump a wall before taking off.** When the bot brushes a wall, the game decides whether it keeps sprinting by where the camera points, not the way it's moving. That made the sim and the game disagree. Jumps that need a bump are left to the searched paths, which keep clear of walls.
- **Stairs.** Coming down on the low step of a stair used to count as missing the landing, so the bot gave up and walked off. Now it walks up onto the stair and carries on.
- **Bottom slabs** work as takeoffs and landings.
- **Less lag:**
  - The background search uses one thread instead of two, and drops jobs more than 48 blocks from the player.
  - Each search spends less effort before it gives up.
  - The planner no longer tries the jump rules on shapes where they never work.
  - Planning ahead waits 2 seconds after it comes up empty, instead of starting again every tick.
  - "No path found" while planning ahead no longer pops up a notification.

## Results

**In the real game, this build** (fresh 26.3 client, `maxFallHeightNoWater 8`, `#goto` the finish and nothing else):

| Course | How far | Time, falls |
|---|---|---|
| Parkour Lab, sections 1 to 10 | all | 0 falls |
| 11 Ladder neos | done | 100 to 150 s, 3 or 4 falls (slower than it was, to look at) |
| 12 to 22 | all | the combo (17) 85 s with 3 falls; the rest quick, 0 falls |
| 23 Ladder tops (new) | done, the hard way | 200 to 800 s, dozens of falls: landing on the top edge of a ladder (a strip 3/16 of a block wide) and stopping there is the hardest thing on the course |
| 24 Soul sand, 25 Water blocks, 26 Finale | all | 9 s, 53 s (2 falls), 54 s (0 falls) |
| Chess | finish | 145 s, 1 fall |
| Candy | finish | 30 s, 1 fall |
| Aqua | checkpoint 3 of 8 (4 of 8 in some runs) | |
| Desert | checkpoint 3 of 8 | it learns the sand, then the drop onto the fence before the water bit |
| Hell | checkpoint 2 of 8 | the start, the first jumps over the lava and back round to stop 1 and 2 all work now |
| Chess (harder), Endurance | not past the start | see below |

The CubeCraft levels that wind a long way round (Hell, Chess harder, Endurance, the back half of Aqua) are where it gets lost: given only the finish, the bot heads for it, and the way there goes off in another direction first. It now explores when it's stuck (somewhere new, on the edge of what its search has seen, never back where it's been), and won't drop into a pit it can't see a way out of, but on these levels that isn't enough yet. Section by section, from checkpoint to checkpoint (the way the scorecard does it), it gets a lot further. A solved-map cache is the proper fix: once it's found the way through a level, it keeps it.

**In the real game, bot v8**: start to finish, all 21 checkpoints, 0 falls, 307 s (stairs and walls and the fence run had already been worked out that session; the rest were cold). The CubeCraft course: 0 falls, 141 s on a cold start. The candy level, start to the end of the recording: 22 s, never off the course.

**In the real game, bot v7** (26.3 client with the default look wobble):
- **Parkour Lab:** start to finish from one `#goto`, all 21 checkpoints, 0 falls, 265 s. Section 20 took 28 s. The bot hopped up onto the rim, walked round the walls, did the neo off the wall top, walked along the rim of the walled wool, went down the stair's halves and dropped onto the low stair, the way you did it on CubeCraft. On a cold start (nothing worked out yet this session), the first full run took 337 s with 0 falls. Most of the extra time was waiting in front of the neo chains (68 s) and the wall bit (about 30 s at the wool while the ledge chain was worked out).
- **The CubeCraft course** (rebuilt 1:1 from your recording): start to the end of the recording from one `#goto`, 0 falls, 109 s. That includes the stair drop at 6001 → 5995, which used to drift off the plan and fall.

**In the sim:** every section plans, and every one lands 12/12 with the aim wobbling. Full table in `scorecard.md`.
