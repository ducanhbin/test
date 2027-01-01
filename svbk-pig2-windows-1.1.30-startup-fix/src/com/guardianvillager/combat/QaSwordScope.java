package com.guardianvillager.combat;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.registries.ForgeRegistries;

/** Only the local integrated singleplayer saves under the dcmm physical saves directory. */
public final class QaSwordScope {
    private static final String INTEGRATED = "net.minecraft.client.server.IntegratedServer";
    private static Path gameDir;
    private static Path verifiedSave;
    private static WeakReference<Object> verified = new WeakReference<>(null);
    private static boolean approved, revoked;

    private QaSwordScope() {}

    public static synchronized void configure(Path path) {
        // Retain the supplied lexical path; begin must reject a path alias, not
        // silently normalize it into the approved profile.
        if (!Objects.equals(gameDir, path)) {
            gameDir = path;
            verifiedSave = null;
            verified = new WeakReference<>(null);
            approved = false;
            revoked = false;
        }
    }

    private static boolean validSyntax(Path path, boolean allowRootDot) {
        if (path == null || !path.isAbsolute()) return false;
        for (int i=0;i<path.getNameCount();i++) {
            String name = path.getName(i).toString();
            if ("..".equals(name)) return false;
            // Vanilla LevelResource.ROOT is "."; tolerate that final benign
            // component only, not an arbitrary lexical traversal.
            if (".".equals(name) && !(allowRootDot && i == path.getNameCount()-1)) return false;
        }
        return true;
    }

    /** Only a Forge server lifecycle event may begin a generation. No implicit arm from tick/join. */
    public static synchronized boolean begin(Object candidate) {
        if (candidate != null && candidate == verified.get()) {
            if (revoked) return false;
            if (approved) return isQaServer(candidate);
        }
        verified = new WeakReference<>(candidate);
        verifiedSave = null;
        approved = false;
        revoked = false;
        if (!(candidate instanceof MinecraftServer server) || !isIntegrated(candidate) || gameDir == null) return false;
        try {
            // m_6992_() on IntegratedServer is true once its published LAN port
            // (f_120017_) is > -1. This is not a dedicated or LAN server mode.
            if (server.m_6992_()) { revoked = true; return false; }
            String appdata = System.getenv("APPDATA");
            if (appdata == null || appdata.isBlank()) return false;
            Path app = Path.of(appdata);
            if (!validSyntax(app,false) || !validSyntax(gameDir,false)) return false;
            Path expected = app.resolve(".minecraft").resolve("versions").resolve("dcmm").normalize();
            if (!gameDir.equals(expected) || !gameDir.toRealPath().equals(expected)
                || !Files.isDirectory(expected,LinkOption.NOFOLLOW_LINKS)) return false;
            Path saves = expected.resolve("saves");
            Path realSaves = saves.toRealPath();
            if (!realSaves.equals(saves) || !Files.isDirectory(realSaves,LinkOption.NOFOLLOW_LINKS)) return false;
            Path reported = server.m_129843_(LevelResource.f_78182_);
            if (!validSyntax(reported,true)) return false;
            // Resolve the supplied path first; compare with its normalized form
            // to refuse symlink/junction escape or even a redirect to a sibling.
            Path physical = reported.toRealPath();
            if (!reported.normalize().equals(physical) || !realSaves.equals(physical.getParent()) ||
                !Files.isDirectory(physical,LinkOption.NOFOLLOW_LINKS)) return false;
            if (server.m_6992_()) { revoked = true; return false; }
            verifiedSave = physical;
            approved = true;
            TargetDiagnostics.note("LOCAL dcmm sword scope accepted exact singleplayer save=" + physical.getFileName());
            return true;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            TargetDiagnostics.note("LOCAL dcmm sword scope refused: " + failure.getClass().getSimpleName());
            return false;
        }
    }

    /** Compatibility name kept for existing combat modules. Checks LAN publication on every call. */
    public static synchronized boolean isQaServer(Object candidate) {
        if (candidate == null || !approved || candidate != verified.get() || verifiedSave == null ||
            !(candidate instanceof MinecraftServer server)) return false;
        try {
            if (!server.m_6992_()) return true;
            revoke("published to LAN; local-only sword, bans and late consumer disabled");
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            revoke("LAN publication state unavailable; local scope disabled");
        }
        return false;
    }

    private static void revoke(String why) {
        approved = false;
        revoked = true;
        // Server identity retained for exact lifecycle cleanup, but no
        // subsequent begin on this same revoked server may rearm it.
        System.err.println("[SVBK LOCAL] " + why);
    }

    /** Never clear another generation on a late event from an old integrated server. */
    public static synchronized void reset(Object candidate) {
        if (candidate != null && candidate == verified.get()) {
            approved = false;
            revoked = false;
            verifiedSave = null;
            verified = new WeakReference<>(null);
        }
    }

    private static boolean isIntegrated(Object candidate) {
        return INTEGRATED.equals(candidate.getClass().getName()) &&
            candidate.getClass().getClassLoader() == QaSwordScope.class.getClassLoader();
    }

    /** Registry identity must resolve in both directions. Null means ineligible. */
    public static String typeId(Entity entity) {
        if (entity == null) return null;
        try {
            EntityType<?> type = entity.m_6095_();
            if (type == null) return null;
            ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(type);
            if (key == null || !ForgeRegistries.ENTITY_TYPES.containsKey(key) ||
                ForgeRegistries.ENTITY_TYPES.getValue(key) != type) return null;
            return key.toString();
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            return null;
        }
    }

    /** Includes passive-category mobs such as Pig2; never player, marker, projectile, owned or SVBK helper. */
    public static boolean eligible(Entity entity) {
        if (!(entity instanceof Mob) || entity instanceof Player) return false;
        try {
            for (Class<?> c = entity.getClass(); c != null; c = c.getSuperclass()) {
                if (c.getName().startsWith("com.guardianvillager.")) return false;
            }
            // UUID accessor only: do not resolve an owner or query chunks from an EntityJoinLevelEvent.
            if (entity instanceof OwnableEntity ownable && ownable.m_21805_() != null) return false;
            String type = typeId(entity);
            return type != null && !type.startsWith("guardianvillager:");
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            return false;
        }
    }
}
