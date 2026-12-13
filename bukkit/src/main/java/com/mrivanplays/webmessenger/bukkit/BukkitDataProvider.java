/*
 * Copyright (c) Ivan Pekov 2026
 * Copyright (c) Contributors 2026
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.mrivanplays.webmessenger.bukkit;

import com.mrivanplays.webmessenger.api.Platform;
import com.mrivanplays.webmessenger.core.PlayerInfo;
import com.mrivanplays.webmessenger.core.ServerDataProvider;
import com.mrivanplays.webmessenger.core.ServerInfo;
import com.mrivanplays.webmessenger.core.ServerPing;
import com.mrivanplays.webmessenger.core.util.Either;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;

/**
 * The web server runs on async threads, while most of the Bukkit API may only be used on the main
 * thread. Every call into Bukkit therefore goes through {@link #sync(Callable)}.
 */
public class BukkitDataProvider implements ServerDataProvider {

    private static final long SYNC_TIMEOUT_SECONDS = 5;

    private final ServerPing ping;
    private final WebMessengerBukkit plugin;

    public BukkitDataProvider(WebMessengerBukkit plugin) {
        // getBukkitVersion() is e.g. "1.21.4-R0.1-SNAPSHOT"; getMinecraftVersion() is Paper-only
        this.ping = new ServerPing(Bukkit.getBukkitVersion().split("-", 2)[0], true, Bukkit.getMotd());
        this.plugin = plugin;
    }

    private <T> T sync(Callable<T> task) {
        try {
            if (Bukkit.isPrimaryThread()) {
                return task.call();
            }
            return Bukkit.getScheduler().callSyncMethod(plugin, task).get(SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new CompletionException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CompletionException(e);
        } catch (TimeoutException e) {
            throw new CompletionException("Main thread did not respond in time", e);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new CompletionException(e);
        }
    }

    // must be called on the main thread
    private static Player findPlayer(Either<String, UUID> info) {
        return info.type().isLeft()
                ? Bukkit.getPlayerExact(info.left().get())
                : Bukkit.getPlayer(info.right().get());
    }

    private PlayerInfo toInfo(Player p) {
        return new PlayerInfo(p.getName(), p.getUniqueId(), this);
    }

    @Override
    public PlayerInfo playerInfo(String name) {
        return sync(() -> {
            Player p = Bukkit.getPlayerExact(name);
            return p == null ? null : toInfo(p);
        });
    }

    @Override
    public PlayerInfo playerInfo(UUID uuid) {
        return sync(() -> {
            Player p = Bukkit.getPlayer(uuid);
            return p == null ? null : toInfo(p);
        });
    }

    @Override
    public CompletableFuture<Boolean> performCommand(String command) {
        return CompletableFuture.supplyAsync(
                () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command),
                t -> Bukkit.getScheduler().runTask(plugin, t));
    }

    @Override
    public ServerInfo serverInfo(String serverName) {
        return null;
    }

    @Override
    public Platform type() {
        return PlatformIdentifier.get();
    }

    @Override
    public CompletableFuture<byte[]> retrieveCookieFor(Either<String, UUID> info, String cookie) {
        var spl = cookie.split(":", 2);
        return sync(() -> {
            Player player = findPlayer(info);
            if (player == null) {
                return CompletableFuture.<byte[]>completedFuture(null);
            }
            return player.retrieveCookie(new NamespacedKey(spl[0], spl[1]));
        });
    }

    @Override
    public boolean storeCookie(Either<String, UUID> info, String cookie, byte[] data) {
        var spl = cookie.split(":", 2);
        return sync(() -> {
            Player player = findPlayer(info);
            if (player == null) {
                return false;
            }
            player.storeCookie(new NamespacedKey(spl[0], spl[1]), data);
            return true;
        });
    }

    @Override
    public int onlinePlayers() {
        return sync(() -> Bukkit.getOnlinePlayers().size());
    }

    @Override
    public Collection<PlayerInfo> connectedPlayers() {
        return sync(() -> Bukkit.getOnlinePlayers().stream().map(this::toInfo).toList());
    }

    @Override
    public String name() {
        return "Bukkit";
    }

    @Override
    public CompletableFuture<ServerPing> ping() {
        return CompletableFuture.completedFuture(ping);
    }
}
