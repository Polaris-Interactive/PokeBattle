# PokeBattle

PokeSMP battle system: Showdown bridge to `poke-battle-service` (Node), battle lifecycle, formats, presenter (HUD, VFX, choice UI) and end-of-battle progression through PokeCore.

Modules: `common` (the packet contract shared with the worker), `api` (`com.astralrealms:pokebattle-api`, what other
plugins compile against) and `paper` (the plugin, artifact `com.astralrealms:pokebattle`).

Build: `mvn clean install` with JDK 25 (needs `core-paper` 1.6.3-SNAPSHOT and PokeCore from `maven.astralrealms.fr`
or a local `mvn install`).

## How a battle runs on a server

1. `BattleService.start(BattleRequest.wild(player, signedRoll[, captureFlags]))`: the player's party is packed with
   neutral labels (`1`..`6`) and its current HP, status and PP, standing members first (the lead must stand); fainted
   ones come last, only there to be revived from the bag. The wild creature is the roll PokeCore signed when it
   appeared: catching it redeems that roll. The player is reserved
   here, then network-wide (`pokebattle:player:<uuid>:battle`, `battle.lock-ttl`), and the start goes to the shared
   queue. No reply within `start.timeout` (retried `start.attempts` times with the same id): `NO_WORKER`.
2. Worker packets arrive on `pokebattle.shard.<serverId>`, are put back in order (`seq`) and handled under the
   battle's monitor: lines feed the tracker and the French log (`log-*` messages); requests open the choice UI;
   a refused choice reopens it.
3. The choice UI is the **battle HUD** when AstralHologram is installed (below), otherwise the **choice dialog**,
   built in code, every text a `messages.yml` entry: moves (PP, type, category, power, accuracy), then the team,
   **Ball**, **Sac** and **Fuite**. Choices are checked against the request before they leave. `/combat` reopens
   it; `/combat attaque <n>`, `/combat changer <position>` and `/combat fuite` choose without it.
   - **Ball:** the balls the player carries (stacks whose global key is a ball of PokeCore's `balls.yml`). The capture is **rolled here**
     (`CaptureService`, ball rules with the request's capture flags, the foe's HP from its percentage) and the result
     goes with the choice; the worker ends the battle on a catch.
   - **Sac:** items whose blueprint fixes an effect the simulator applies (`poke-heal`, `poke-revive`,
     `poke-cure-status`, `poke-restore-pp`, read through `ItemMappingService.fixedEffects`), then a target among the
     members it would change. Same YAML in and out of battle.
   - The ball or item is taken from the inventory when the choice leaves, and given back if the worker refuses it.
   - Items are identified by their AstralCore global key (`items:common/pokeball`); the worker only sees the engine id
     PokeCore's `ItemKeys` derives from it (`pokeball`), in the team (held items, balls) and in `ball` / `item` choices.
     A caught creature's ball comes back as an engine id and is mapped back to the key that was sent (else the only
     `balls.yml` ball with that id).
   - The turn timer runs on the worker (`battle.turn-timer-seconds`): when it runs out the AI chooses and the log says
     so.
4. `BattleEndedPacket`: the condition every creature left with is always written; experience, EVs and friendship
   (`rewards.*`) only for a win or a catch (`rewards.experience-on-capture`), to the creatures that fought each
   defeated or caught opponent and still stand. Both go through `ProgressionService.settle` in one transaction. A
   catch first redeems the roll (`CreationService.redeem`: party, else PC), and the caught creature keeps the
   condition the battle left it in. Then the lock is released and `BattleEndEvent` fires (outcomes `WON`, `CAPTURED`,
   `LOST`, `TIE`, `FLED`, `ABORTED`).
   The event carries the request's `tag` (also on `BattleStartEvent`), kept in the Redis context so it is right on
   whichever server ends the battle.
5. A player who leaves: with the request's disconnection policy `HOLD` (the default, `BattleRules.disconnect`), they
   have `battle.disconnect-grace` to come back to this server, then the battle is aborted (no rewards, condition
   kept). With `FORFEIT` (Battle Tower), after `battle.forfeit-grace` (5 s) the battle ends as a **loss** for them
   (the worker gets `BattleEndPacket(result = p2)`, the loss is settled like any other). Either way a server switch
   takes the battle along meanwhile, and a stopping server forfeits nothing: its battles are replayed when the players
   come back (recovery). An abort or forfeit the worker never confirms releases the player (as aborted) after
   `battle.end-timeout`. A forfeit asked while no worker has the battle yet (still starting, or recovering) is sent
   as a forfeit once one replies (`Battle.pendingEnd`). Where the battle runs is read twice from Redis; when both
   reads fail it ends with no winner (aborted), never as a forfeit, so a Redis blip during a server switch costs
   nothing.

## Trainer battles

`BattleRequest.trainer(player, new TrainerOpponent(name, team, ai), format, rules, tag)` battles an NPC trainer:
`team` is 1 to 6 PokeCore `TrainerMember`s (species and form ids, level, optional moves, ability, item global key, nature,
IVs, EVs, gender, shininess, nickname). At the start PokeCore checks the team (`CreationService.validate`, refused as
`ERROR` with the problems logged) and rolls what it leaves out once (`CreationService.complete`). The opponent side
is sent with the trainer's name and `ai` (a worker AI profile: `trainer`, `gym`, `champion`, `league`), with no
condition (a fresh team), and its bag (below).

- `BattleRules` (`WILD`, `TRAINER`, `GYM`): bag, capture and flee for the player (a trainer's creature is never
  caught), and an experience multiplier on top of `rewards.experience-multiplier` (1.5 for trainers and gyms).
  `GYM` allows the bag (GDD v2 Arènes: "Objets du sac autorisés", gyms and the League alike), like the
  `polarisgym` format; no capture, no flee.
- Formats `polaristrainer` and `polarisgym` (`BattleRequest.TRAINER_FORMAT`, `GYM_FORMAT`) are the worker's.
- The log names the trainer (`log-trainer-challenge`, `log-trainer-sends`, `foe-name-trainer`) and so do the end
  messages (`battle-won-trainer`, `battle-lost-trainer`). The stage shows the trainer's active creature and changes it
  on every switch. Prize money, badges, level caps and the NPC itself belong to the caller (PokeTrainers), through
  the tag on `BattleEndEvent`.

## Mega Evolution

Once per battle, as the games allow it, where all of these hold:
- the **format** allows it (worker `formats.json`, `polaris.mega`: `polaristrainer`, `polarisgym`, `polaristower`,
  `polaristowerdoubles`; never `polariswild`);
- the **request** allows it: `BattleRules.mega` (`rules.withMega(true)`, `request.withMega(true)`, `request.allowMega()`),
  off in `WILD`, `TRAINER` and `GYM` (callers opt in);
- the player carries the **Mega Ring**: the item whose AstralCore global key is `mega.yml` `ring-item` (empty by default:
  nobody can) in their inventory, read when the battle starts;
- the creature on the field **holds its Mega Stone** (its held item, whose Showdown id the engine knows).

The start packet then marks the player's side `mega`; an AI opponent's side is `mega` whenever the request allows it
(its creatures only Mega Evolve with a stone content gave them, and only with a profile that does:
`league`). The worker offers it in the request (`canMegaEvo`), so the choice UI shows a **Méga-Évolution** toggle
with the moves (dialog `mega-button` / `mega-button-armed`, HUD `hud-mega-button` / `hud-mega-button-armed`) only on
turns it can be used: on, the next move is sent as `move N mega` (singles; doubles have no toggle yet). The log shows
`log-mega`.

- **Events:** `MegaEvolvePreEvent` (cancellable, the player's thread, before `move N mega` leaves: cancelled, the
  choice is refused with `mega-refused`), `MegaEvolvedEvent` (after the worker's `-mega` line, the player's creature or
  the opponent's: species, Mega forme id, stone id, turn, tag; not fired again by a resync).
- **Progression fact `mega.ring`**: 1 when the player carries the ring, 0 when not, empty before their inventory was
  read (`[poke-fact] mega.ring >= 1`, `%pokecore_fact:mega.ring%`). Refreshed on join, pick-up, drop, closed
  inventory, every `mega.yml` `refresh-interval` (30 s) and at every battle start.
- **Display:** the creature keeps its base species' name, model and card (the species bundle has no Mega formes yet);
  the battle tracker records the forme (`BattleTracker.forme`) for when it does. What `poke-species-builder` must add:
  Showdown's Mega formes (`<species>-Mega`, `-Mega-X`, `-Mega-Y`) as PokeCore variants of the base species (types,
  base stats, ability, weight), their names (`species.<id>` form names) and models, mapped from the engine's forme id
  (`charizardmegax` style, `detailschange`).
- Nothing is written: the creature is its base forme again after the battle.

## Trainer AI profiles and bags

`TrainerOpponent(name, team, ai, bag)`: `ai` is a profile id of the worker's `config/ai-profiles.json` (`trainer`, the
default when null; `champion`, `league`; `gym`), `bag` a list of `AiBagItem(item global key, count)`. At the start
each bag item's battle effects are read from its blueprint (as for the player's bag; an item with none is left out
with a warning) and sent as `BattleSide.bag` (engine id, count, effects). The AI uses them through the same `item`
choice (`log-item-foe`), by its profile's item rules; the format must allow the bag (`polaristrainer`, `polarisgym`).

## Bosses (several HP bars)

`BattleRequest.withBoss(BossSpec)` makes the wild creature a boss (Barons now, raids later): `bars` HP bars, each worth
its maximum HP. When the active bar falls to 0 and bars remain, the worker refills its HP and takes one bar off: no
faint, no switch, no experience for that bar (the last one faints as usual and gives the win's experience once).

- `BossSpec(bars, barsLeft, hpLeft, ivs, captureForbidden)`, built with `BossSpec.of(bars)` (fresh, own IVs, never
  caught) and `withState(barsLeft, hpLeft)`, `resume(BossState)`, `withIvs(0-31 | KEEP_IVS)`,
  `withCaptureForbidden`. `ivs` sets Attack, Defense, Sp. Atk, Sp. Def and Speed only: the HP IV stays the creature's,
  so a bar is its own maximum HP at its level (Barons doc). `hpLeft` `FULL` (0) is a full bar. Build it this way only: raid shields and turn limits will be
  new components with neutral defaults.
- **HP lost stays lost:** start the next battle against the same boss with `spec.resume(previousState)`. One battle per
  boss at a time is the caller's job (PokeSpawn's Baron lock).
- `captureForbidden`: the battle's capture is off (no ball button) and the worker refuses a ball anyway.
- **End:** `BattleEndEvent.boss()` → `Optional<BossState(bars, barsLeft, hpLeft, maxHp, knockedOut)>` (empty without a
  boss, or for a battle that never started), `bossKnockedOutBy()` → the player when its last bar fell in this battle.
  `BossState.fraction()` is the HP left over every bar, for a health bar outside battles. `BattleEndEvent` may fire twice
  for one battle (recovery, or a stop the worker did not confirm): per `battleId`, an event with `boss()` present
  supersedes an earlier one with `boss()` empty (never first-wins), and once one with `boss()` was applied later ones
  are ignored. `endMayFollow()` is true on the release after an unconfirmed stop (`ABORTED`, `boss()` empty meaning
  unknown, not unchanged): the worker's real end may still be settled within `battle.end-timeout` and fire again with
  the boss state, so keep the boss locked until then.
- `BossBarBrokenEvent(battleId, playerId, format, barIndex, bars, barsLeft, turn, tag)` after each bar that falls but
  the last (once per bar as the battle shows it, not again on a resync), off the main thread.
- **UI:** `boss-bars` (default "Barre %bar%/%bars%", counting up from 1; `%left%` = bars left, `%bars%`, `%bar%` = the
  bar being fought) after the opponent's name on the HUD card, on
  the screen overlay's HP line and in the dialog (`dialog-field` `%foeboss%`, `dialog-field-foe`); `log-boss-bar-broken`
  in the log. The bars come from the worker's `|polaris-boss|` lines, so another shard or a recovery shows them too.
- Protocol: `BattleSide.boss` (`BattleBoss`) and `BattleEndedPacket.boss` (`BattleBossState`), optional trailing fields
  (contract vectors regenerated): deploy PokeBattle and the worker together. `BattleEndedPacket` reads its boss only
  when bytes remain, so an end record stored in Redis by the code before bosses still settles (with no boss).

## Raids (1 to 4 players against one boss)

`PokeBattleAPI.get().raids().start(RaidRequest)` → `CompletableFuture<RaidHandle>` (fails with a `RaidStartException`
carrying a `BattleStartResult` and the player at fault, wrapped in a `CompletionException` by dependent stages).

- **Design:** Showdown has no 4-vs-1 format. Every player fights **their own battle against a mirror of the boss**
  (format `polarisraid`, side p1, an ordinary battle of this server: locks, presenter, HUD, recovery, re-attach), and
  the worker coordinates the mirrors turn by turn (see the worker README, "Raids"): the boss's real HP, status and stat
  stages are summed and set back in every mirror; it attacks one standing player at random first; shields; lives; the
  turn limit; damage per player.
- `RaidRequest(players, boss, rules, tag)`: 1 to 4 `RaidPlayer(player, lead)` on this server (no late join);
  `RaidBoss.of(species, form, level)` + `withMaxHp` (**absolute max HP**: the caller applies the star and player-count
  multipliers to `RaidService.ownMaxHp(species, form, level)`), `withMoves` (empty: the worker picks the first Random
  Battle set of a final form, else the last four level-up moves), `withAbility`, `withNature`, `withIvs` (default 31),
  `withNickname`; `RaidRules.of(lives, turnLimit)` + `withShields(RaidShield(atHpFraction, turns,
  damageTakenMultiplier, areaMove | null = boss pick, "boss-pick" too))`, `withBag`, `withMega`, `withAi` (default
  `trainer`), `withTurnTimer` (0: `battle.turn-timer-seconds`). Every number is the caller's content; nothing GDD-specific
  is built in.
- **Each player's battle writes nothing** (no condition, experience or capture; everyone enters at full health) and
  never ends on a disconnection: the worker passes a turn whose timer runs out. A KO'd creature costs a life, skips the
  next turn, then comes back at full HP. Its `BattleEndEvent` is `WON` (victory), `LOST` (defeat) or `ABORTED`; the
  player gets `raid-won|lost|aborted`, rewards are the caller's.
- `RaidHandle`: `raidId`, `players`, `battleOf(player)`, `tag`, `result()` (completes after `RaidEndedEvent`),
  `abort(reason)`. `RaidService`: `find`, `raidOf(player)`, `result(raidId)`, `status(raidId)`, `ownMaxHp`.
- **Results on any server (contract with PokeRaids):** every raid end is stored once in the raid's durable record,
  Redis hash `pokebattle:raid:<id>:result` (`host, startedAt, players, lives, turn` from the host, `ended` = the
  `RaidEndedPacket`, base64), kept `raid.result-ttl` (**7 days**) after the end; the worker writes it too
  (`RAID_RESULT_TTL_SECONDS`, keep both equal). `ended` is set with `HSETNX`: **the first end stored is the raid's
  result for good** (the worker's, or an abort stored by the host or by a server that found the raid dead), and the host
  always ends a raid with the stored end, so `RaidEndedEvent` and every later read agree. `result(raidId)` reads it from
  any server, the host included after a restart or a crash; empty means *running or unknown*, which
  `status(raidId)` tells apart: `RUNNING` (worker beating, or worker dead while the host still holds its lease),
  `ENDED`, `UNKNOWN` (no worker ever accepted it, or older than the TTL: the worker opens the durable record with
  the raid's host, players and lives in the same step as its claim, so a raid a worker took is never `UNKNOWN`). A **dead raid** (worker gone and host lease lapsed, or its
  worker record gone) is stored as `ABORTED` (reason `raid lost`, damage and lives from its last recorded turn) the
  first time any server asks: `result` never stays empty for a dead raid (`RaidRecords.verdict`, `RaidServiceImpl.resolve`).
- **Events (host server, usually async):** `RaidStartPreEvent` (cancellable: `REFUSED`), `RaidStartEvent(raidId,
  players, tag)`, `RaidTurnEvent(raidId, turn, turnLimit, bossHp, bossMaxHp, shield (1-based, 0 none),
  shieldTriggered, players[playerId, livesLeft, damage, state act|skip|out|left], tag)` with `bossHpFraction()`,
  `shieldActive()` (in order, an older turn dropped), `RaidEndedEvent(RaidResult(raidId, outcome VICTORY|DEFEAT_LIVES|
  DEFEAT_TURNS|ABORTED, reason, turns, bossHp, bossMaxHp, players[playerId, battleId, damage, damageFraction,
  livesLost, livesLeft, present], tag))`.
- **Recovery:** a dead worker's raid is **resumed** on another worker (replayed from its Redis log) as soon as a
  player's server recovers their battle. The host keeps a lease (`raid.host-lease`, 30 s, refreshed every
  `recovery.check-interval`): a host that **stops aborts** its raids at once (`host stopping`, `RaidEndedEvent ABORTED`
  fired locally), one that **crashes** has them aborted by the worker ~10-20 s after its lease lapses (read the end
  back with `result(raidId)`). A raid whose worker died and that no player's server recovered within
  `raid.dead-worker-grace` (60 s) is aborted by its host; one whose end the host missed is ended from the record. An
  abort the worker never confirms is taken as aborted after twice `battle.end-timeout`, **finally**: the stop is sent
  again, every player's own battle is stopped **on whichever server shows it** (here: `abort`; elsewhere: a
  `BattleEndPacket(aborted)` on the shared fanout exchange `pokebattle.shard-control`, which every server binds its
  own exclusive queue to and acts on only for a battle it shows, routed by each battle's record; never a per-server
  `pokebattle.shard.<id>` exchange, which is gone with a crashed server while AstralCore's registry still lists it for
  up to a minute, and a publish to a missing exchange closes the sender's channel; a server obeys only `aborted` from
  another server), the abort is stored as the result (unless an end was stored first, which
  then wins), `RaidEndedEvent` fires and a later end from the worker is dropped; the lease goes too.
- **HUD/dialog/overlay:** after the boss's name, `raid-status` (`%shield%` = `raid-shield` while it is up, `%turn%/
  %limit%`, `%lives%/%max-lives%`); the boss's HP bar is the raid's (a percentage). Log: `log-raid-shield`,
  `log-raid-life-lost`, `log-raid-out`, `log-raid-skip`, `log-raid-return`. The other players' damage shows as a hit on
  the boss when the turn re-syncs it.
- Protocol: `RaidStartPacket` 0x0A, `RaidEndPacket` 0x0B, `RaidTurnPacket` 0x0C, `RaidEndedPacket` 0x0D (contract
  vectors regenerated): deploy PokeBattle and the worker together.

## API

- `PokeBattleAPI.get().battles()`: `start(BattleRequest)`, `battleOf`, `inBattle`, `abort`.
- `BattleRequest` (`wild`, `trainer`, `withMega`, `withDisconnect`, `withRules`, `at`, `withSpots`, `withTag`,
  `withLead`, `withStandIns`, `withBoss`; `allowMega()`, `disconnectPolicy()`), `BossSpec`, `BossState`, `BattleRules(bag, capture, flee,
  experienceMultiplier, mega, disconnect)` (`withMega`, `withDisconnect`), `DisconnectPolicy` (`HOLD`, `FORFEIT`),
  `TrainerOpponent(name, team, ai, bag)` (`DEFAULT_AI`, `withAi`, `withBag`), `AiBagItem(item, count)`.
- Events: `BattleStartEvent`, `BattleResumeEvent`, `BattleEndEvent` (`boss()`, `bossKnockedOutBy()`, `endMayFollow()`),
  `MegaEvolvePreEvent`, `MegaEvolvedEvent`, `BossBarBrokenEvent`; raids: `RaidStartPreEvent`, `RaidStartEvent`,
  `RaidTurnEvent`, `RaidEndedEvent`.
- `PokeBattleAPI.get().raids()`: `RaidService` (see "Raids").
- Pokédex: once a worker has taken a battle, every creature of the opponent's side (the wild creature, or the
  trainer's whole team) is marked as seen in the player's Pokédex through PokeCore's
  `PokedexService.markSeen(player, species, form, SeenSource.BATTLE)` (first time only for its event and analytics).

## Analytics

Through PokeCore's `PokeAnalytics` (`PokeBattleAnalytics`, declared at enable; PokeCore's `analytics.*` switches):

| Event | v | Properties |
|---|---|---|
| `battle_mega_used` | 1 | `battle_id`, `format`, `mega_side` (`player`, `opponent`), `species`, `mega_forme`, `stone`, `turn` |
| `battle_boss_bar_broken` | 1 | `battle_id`, `format`, `bar_index` (the bar that fell, 1 first), `bars_total`, `bars_left` (the refilled one included), `turn` |
| `raid_battle_ended` | 1 | on the raid's host: `raid_id`, `outcome` (`victory`, `defeat_lives`, `defeat_turns`, `aborted`), `turns`, `players_count` |
| `raid_shield_triggered` | 1 | on the raid's host: `raid_id`, `shield_index` (1 first), `turn` |

Raids send no per-turn event (too chatty): `RaidTurnEvent` is there for content that needs it.

PokeBattle sends no battle-end event of its own (none existed before bosses either): the boss outcome reaches content
through `BattleEndEvent.boss()`, and the caller (PokeSpawn Barons) tracks its own end analytics.

## Configuration (v2 keys)

| Key | Default | |
|---|---|---|
| `battle.forfeit-grace` | `5s` | `FORFEIT` battles: time away before the loss |
| `raid.host-lease` | `30s` | a raid host's lease in Redis; the worker aborts a raid whose host lease is gone |
| `raid.result-ttl` | `7d` | how long a raid's end stays readable from any server (`RaidService.result`); match the worker's `RAID_RESULT_TTL_SECONDS` |
| `raid.dead-worker-grace` | `60s` | a raid whose worker died waits this long for a player's server to recover it before its host aborts it |
| `mega.yml` `ring-item` | `""` | the Mega Ring's global key; empty: nobody can Mega Evolve (poke-content sets it) |
| `mega.yml` `refresh-interval` | `30s` | inventory re-check for the ring |

Mega Evolution has its own file, `mega.yml`, loaded **with merged defaults** (`loadConfigurationWithDefaults`): the
deployed file (`poke-content/config/PokeBattle/mega.yml`) only holds what differs, the ring's key. A `mega:` section
left in an older `config.yml` is ignored. PokeBattle's `config.yml` itself is still loaded without merged defaults
(sections whose absence means off): a deployed copy written before `battle.forfeit-grace` reads it at its default
(`forfeitGraceOrDefault`).

## Recovery and re-attach

- **Only one shard settles a battle:** it claims `settledBy` in the battle's Redis hash first.
- **The battle's context** (format, player, creature ids, foes, signed roll, options) is saved in Redis
  (`pokebattle:battle:<id>:context`) before the start, with the lock's TTL.
- **Dead worker:** every `recovery.check-interval` the shard compares each battle's worker `instance` with that worker's
  heartbeat. If it is gone, the shard sends `BattleRecoverPacket` to the start queue. Another worker replays the
  battle, and the shard starts its view over from the resync update (`|polaris-resync|`, sequence 0). An end the shard
  missed (stored in the hash as `ended`) is settled from Redis.
- **Server switch, or a stopped shard:** a player who joins with a battle lock gets the battle rebuilt from its context
  (creatures read back from their storage). The shard records itself in the hash, then:
  - attaches to the worker (`BattleAttachPacket`, which resends the battle from 0);
  - recovers it, if its worker is dead;
  - or settles its stored end.
  The shard they left lets the battle go once the hash names another shard, instead of aborting it after the grace.
- **Shutdown no longer aborts battles.** They run on and are re-attached when their players come back. A player who
  never returns is aborted by the worker after `ABSENT_TURNS` turn timers in a row.
- **Limits:**
  - A choice sent just before a worker died can be lost; the new worker asks again. A ball or item spent on it counts
    as used.
  - A battle whose end is only settled from Redis (no lines seen by the settling shard) gets the creatures' condition
    but may miss rewards earned in its last lines.

## Arenas (PolarisInstances)

Gyms and ranked battles take place in **arenas**: one instance per battle on an arena server (VoidPaper with
PolarisInstances and the Poké stack), built from an instance template.

1. **The player's server** (with PolarisInstances-Bridge) asks for an instance of type `pokebattle-arena` with the
   arena's template (`templates/pokebattle-arena/<template>.yml` on the arena servers). The battle
   travels in the metadata as JSON (`pokebattle.battle`, `ArenaBattle`). Try it with
   `/pokebattle arena <player> <template> <species> [level]`.
2. **The arena server** (with PolarisInstances) starts the battle when the player enters the instance. The battle is
   staged at the template's `arena.stage-spawn` spawn point (default `stage`): the player's side stands there, facing
   the opponent. Without that spawn point, the battle is laid in front of where the player arrives. A caught creature
   is recorded as met in the template.
3. When the battle ends, the arena closes after `arena.return-delay` and the player goes back to their server. If they
   leave mid-battle, the battle is re-attached wherever they join next, like any other.

The arena server rolls the wild opponent itself, so its roll can be redeemed there. Trainer, gym and ranked battles
will add their own fields to `ArenaBattle`. A template only needs:

```yaml
schematics:
  - { file: arena.schem, position: [0, 64, 0] }
spawns:
  default: { x: 0.5, y: 65, z: -6.5, yaw: 0, pitch: 0 }
  stage: { x: 0.5, y: 65, z: -3.5, yaw: 0, pitch: 0 }
```

## Battle HUD (AstralHologram)

With AstralHologram on the server (optional dependency), a Java player plays the battle in a mouse HUD laid out like
a handheld battle screen: their creature's card top left and the opponent's top right (health bars), the turn and
its timer between them, a grid of buttons bottom left (Attaque, Équipe, Capture, Sac, Fuite, then the moves, team,
balls, bag and targets, paged with **Suivant**, **Retour** to go back) and the last log lines bottom right. Hovering a
move shows its type, category, power and accuracy. The HUD closes `hud.close-delay` after the battle ends.

The camera follows the battle (`hud.camera`). The stage is laid in front of where the player stood when the battle
started: the two creatures' spots, 6 blocks apart. Each update plays a shot per cue (a move from either side, a switch,
a K.O., a capture, the end), then the camera goes back to `idle`, over the shoulder of the player's creature, and only
then does the menu show. A run lasts at most `max-sequence` (GDD: 6 s), and **F** skips it. The HUD glides with the
camera, so it stays on screen.

- Built in code (`ui/hud`): texts are `messages.yml` entries (`hud-*`, plus the dialog's button texts), placement
  and looks are `hud` in `config.yml`. `/hologram hud edit` while the HUD is open prints `position:` blocks that
  paste into `hud.elements`; `/pokebattle reload` applies them to the next HUD.
- `hud.closeable: false` by default: sneaking does not leave a battle. If the HUD closes anyway (another HUD, a
  teleport, an AstralHologram reload), the log goes to the chat and the HUD comes back with the next choice or
  `/combat`.
- The dialog is used instead with `hud.enabled: false`, for Bedrock players (Floodgate UUIDs: display entities do not
  exist on Bedrock), and for the rest of a battle whose HUD could not open.

Admin: `/pokebattle wild <player> <species> [level]`, `/pokebattle abort <player>`, `/pokebattle reload`
(`pokebattle.admin`).

Bundle translation keys the battle texts use: `species|move|type|status|stat|ability|item|condition|category.<id>.name`
(simulator ids; `condition` covers weather, hazards and volatile effects, `category` is `physical|special|status`).

Not there yet: Bedrock forms, staging and effects; evolution prompts and choosing which move to forget after a
battle.
