package com.astralrealms.poke.battle;

import java.io.File;
import java.util.concurrent.TimeUnit;

import org.bukkit.plugin.ServicePriority;
import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.cache.CacheService;
import com.astralrealms.core.messaging.MessagingService;
import com.astralrealms.core.paper.AstralPaperAPI;
import com.astralrealms.core.paper.plugin.AstralPaperPlugin;
import com.astralrealms.core.platform.executable.exception.ExecutableParseException;
import com.astralrealms.poke.battle.arena.ArenaBattles;
import com.astralrealms.poke.battle.arena.ArenaRequests;
import com.astralrealms.poke.battle.command.BattleCommand;
import com.astralrealms.poke.battle.command.PokeBattleCommand;
import com.astralrealms.poke.battle.configuration.MegaConfiguration;
import com.astralrealms.poke.battle.configuration.PokeBattleConfiguration;
import com.astralrealms.poke.battle.configuration.PokeBattleMessages;
import com.astralrealms.poke.battle.listener.BattleConnectionListener;
import com.astralrealms.poke.battle.listener.HudRefreshListener;
import com.astralrealms.poke.battle.listener.StagingListener;
import com.astralrealms.poke.battle.network.BattleTransport;
import com.astralrealms.poke.battle.network.PokeBattleExchanges;
import com.astralrealms.poke.battle.network.PokeBattlePacketRegistry;
import com.astralrealms.poke.battle.network.ShardControlListener;
import com.astralrealms.poke.battle.network.ShardPacketListener;
import com.astralrealms.poke.battle.service.BattleLocks;
import com.astralrealms.poke.battle.service.BattleRecords;
import com.astralrealms.poke.battle.raid.RaidServiceImpl;
import com.astralrealms.poke.battle.service.BattleServiceImpl;
import com.astralrealms.poke.battle.service.MegaRings;
import com.astralrealms.poke.battle.ui.BattleStages;
import com.astralrealms.poke.battle.ui.BattleUi;
import com.astralrealms.poke.battle.ui.ChoiceDialogs;
import com.astralrealms.poke.battle.ui.DialogUi;
import com.astralrealms.poke.battle.ui.PacedUi;
import com.astralrealms.poke.battle.ui.hud.HudUi;
import com.astralrealms.poke.battle.ui.stage.AstralSkillEffects;
import com.astralrealms.poke.battle.ui.stage.CreatureActors;
import com.astralrealms.poke.battle.ui.stage.MoveEffects;
import com.astralrealms.poke.battle.ui.stage.MoveMotions;
import com.astralrealms.poke.battle.ui.stage.MoveSkills;
import com.astralrealms.poke.battle.ui.stage.PokeEntitiesActors;
import com.astralrealms.poke.battle.ui.stage.StagedUi;
import com.astralrealms.poke.core.PokeCoreAPI;
import com.astralrealms.poke.core.api.service.BattleStatus;
import com.astralrealms.poke.core.species.Species;

import lombok.Getter;

@Getter
public final class PokeBattle extends AstralPaperPlugin {

    // Configuration
    private volatile PokeBattleConfiguration configuration;
    /** How moves move their creature on stage ({@code motions.yml}, content from poke-content). */
    private volatile MoveMotions motions = MoveMotions.NONE;
    private volatile MoveSkills moveSkills = MoveSkills.NONE;
    private volatile ChoiceDialogs dialogs;
    private BattleUi ui;
    private final BattleStages stages = new BattleStages();

    // Infrastructure
    private MessagingService messaging;
    private CacheService cache;

    // Services
    private BattleServiceImpl battles;
    /** The raids this server hosts. */
    private RaidServiceImpl raids;
    /** {@code mega.yml}, with merged defaults. */
    private volatile MegaConfiguration mega = MegaConfiguration.NONE;
    /** Who carries the Mega Ring; the progression fact {@code mega.ring}. */
    private MegaRings megaRings;
    /** Sends players to arenas, null without PolarisInstances-Bridge. */
    private @Nullable ArenaRequests arenas;

    @Override
    public void onEnable() {
        super.onEnable();

        // Configuration
        this.loadConfiguration();

        // Infrastructure
        this.messaging = new MessagingService(this, AstralPaperAPI.credentialsProvider(), new PokeBattlePacketRegistry());
        this.messaging.connect();
        this.cache = new CacheService(this, AstralPaperAPI.credentialsProvider());
        this.cache.connect();

        // Services
        this.megaRings = new MegaRings(this);
        String shardId = AstralPaperAPI.serverInformation().id();
        BattleTransport transport = new BattleTransport(this.messaging);
        BattleRecords records = new BattleRecords(this.cache);
        this.battles = new BattleServiceImpl(this, transport, new BattleLocks(this.cache), records, shardId);
        this.raids = new RaidServiceImpl(this, this.battles, transport, records, shardId);
        this.dialogs = new ChoiceDialogs(this.battles, this.configuration.dialog().moveColumns());
        DialogUi dialogUi = new DialogUi(this::dialogs);
        BattleUi chosen = dialogUi;
        if (this.getServer().getPluginManager().isPluginEnabled("AstralHologram")) {
            HudUi hudUi = new HudUi(this, this.battles, dialogUi);
            this.registerListeners(hudUi);
            chosen = hudUi;
        }
        // The creatures on stage, whichever UI the player has; PokeEntities' types are only loaded when it is there
        CreatureActors actors = this.getServer().getPluginManager().isPluginEnabled("PokeEntities")
                ? new PokeEntitiesActors(this.getSLF4JLogger())
                : null;
        // What moves look like on stage; AstralSkill's types are only loaded when it is there
        MoveEffects effects = this.getServer().getPluginManager().isPluginEnabled("AstralSkill")
                ? new AstralSkillEffects(this)
                : null;
        PacedUi paced = new PacedUi(this, new StagedUi(this, chosen, actors, effects));
        this.registerListeners(paced);
        this.ui = paced;
        this.messaging.registerExchange(PokeBattleExchanges.shard(shardId), new ShardPacketListener(this, this.battles, this.raids));
        // Shared by every server: a raid's host stops the battles shown elsewhere through it (never a per-server one)
        this.messaging.registerExchange(PokeBattleExchanges.SHARD_CONTROL, new ShardControlListener(this, this.battles));
        PokeBattleAPI.initialize(new PokeBattleApiImpl(this));
        // PokeCore refuses to hold (daycare, gym...) a creature of a player in a battle
        this.getServer().getServicesManager().register(BattleStatus.class, this.battles::inBattle, this,
                ServicePriority.Normal);

        // Listeners
        this.registerListeners(new BattleConnectionListener(this.battles));
        this.registerListeners(this.megaRings);
        // Mega Ring owners as the progression fact mega.ring; analytics listed for /pokecore analytics
        this.megaRings.start();
        PokeCoreAPI.get().analytics().declare(PokeBattleAnalytics.all());
        StagingListener staging = new StagingListener(this);
        this.registerListeners(staging);
        staging.start();
        // Arenas: PolarisInstances' types are only loaded when it is there
        if (this.getServer().getPluginManager().isPluginEnabled("PolarisInstances"))
            this.registerListeners(new ArenaBattles(this));
        if (this.getServer().getPluginManager().isPluginEnabled("PolarisInstances-Bridge"))
            this.arenas = new ArenaRequests(this);
        // AstralHud: its boss bar hides in battle (%pokecore_in_battle%), re-picked at once on start and end
        if (this.getServer().getPluginManager().isPluginEnabled("AstralHud")) {
            try {
                this.registerListeners(new HudRefreshListener(this));
            } catch (ExecutableParseException e) {
                this.getSLF4JLogger().warn("AstralHud has no [hud-update] action: its boss bar follows battles at its own pace", e);
            }
        }

        // Tasks: recover the battles of dead workers, settle ends this server missed
        long checkInterval = this.configuration.recoveryOrDefault().checkInterval().toMillis();
        this.getServer().getAsyncScheduler().runAtFixedRate(this, _ -> {
            this.battles.checkBattles();
            // The raids hosted here keep their workers running them
            this.raids.refreshLeases();
        }, checkInterval, checkInterval, TimeUnit.MILLISECONDS);

        // Commands
        this.registerAsyncCompletion("species", _ -> PokeCoreAPI.get()
                .species()
                .enabledSpecies()
                .stream()
                .map(Species::id)
                .toList());
        this.registerCommand(new BattleCommand());
        this.registerCommand(new PokeBattleCommand());
    }

    @Override
    public void onDisable() {
        super.onDisable();

        if (this.megaRings != null)
            this.megaRings.stop();
        // Raids first: their players' battles end with them
        if (this.raids != null)
            this.raids.shutdown();
        if (this.battles != null)
            this.battles.shutdown();
        if (this.ui != null)
            this.ui.shutdown();
        if (this.cache != null)
            this.cache.disconnect();
        if (this.messaging != null)
            this.messaging.disconnect();
    }

    @Override
    public void loadConfiguration() {
        this.configuration = this.loadConfiguration("config.yml", PokeBattleConfiguration.class);
        this.mega = this.loadConfigurationWithDefaults("mega.yml", MegaConfiguration.class);
        this.loadEnum("messages.yml", PokeBattleMessages.class);
        this.motions = MoveMotions.load(new File(this.getDataFolder(), "motions.yml"), this.getSLF4JLogger());
        this.getSLF4JLogger().info("{} move motions loaded", this.motions.size());
        this.moveSkills = MoveSkills.load(new File(this.getDataFolder(), "move-skills.yml"));
        this.getSLF4JLogger().info("{} move skill mappings loaded", this.moveSkills.size());
        if (this.battles != null)
            this.dialogs = new ChoiceDialogs(this.battles, this.configuration.dialog().moveColumns());
    }

    /**
     * Logs only with {@code settings.debug}.
     */
    public void debug(String message, Object... arguments) {
        if (this.configuration.settings().debug())
            this.getSLF4JLogger().info(message, arguments);
    }
}
