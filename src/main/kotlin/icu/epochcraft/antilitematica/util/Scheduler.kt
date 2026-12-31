package icu.epochcraft.antilitematica.util

import org.bukkit.Bukkit
import org.bukkit.entity.Entity
import org.bukkit.plugin.Plugin
import java.util.concurrent.TimeUnit

/** Paper/Spigot 使用 Bukkit 调度器，Folia 调用 Paper 提供的区域调度 API。 */
object Scheduler {
    val isFolia: Boolean = try {
        Class.forName("io.papermc.paper.threadedregions.RegionizedServer", false, Scheduler::class.java.classLoader)
        true
    } catch (_: ClassNotFoundException) {
        false
    }

    fun global(plugin: Plugin, task: Runnable) {
        if (isFolia) Bukkit.getGlobalRegionScheduler().execute(plugin, task)
        else Bukkit.getScheduler().runTask(plugin, task)
    }

    fun globalLater(plugin: Plugin, delayTicks: Long, task: Runnable) {
        if (delayTicks <= 0) return global(plugin, task)
        if (isFolia) Bukkit.getGlobalRegionScheduler().runDelayed(plugin, { task.run() }, delayTicks)
        else Bukkit.getScheduler().runTaskLater(plugin, task, delayTicks)
    }

    fun async(plugin: Plugin, task: Runnable) {
        if (isFolia) Bukkit.getAsyncScheduler().runNow(plugin) { task.run() }
        else Bukkit.getScheduler().runTaskAsynchronously(plugin, task)
    }

    fun asyncTimer(plugin: Plugin, delayTicks: Long, periodTicks: Long, task: Runnable): TaskHandle {
        if (isFolia) {
            val scheduled = Bukkit.getAsyncScheduler().runAtFixedRate(
                plugin, { task.run() }, delayTicks * 50L, periodTicks * 50L, TimeUnit.MILLISECONDS,
            )
            return TaskHandle { scheduled.cancel() }
        }
        val scheduled = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, delayTicks, periodTicks)
        return TaskHandle { scheduled.cancel() }
    }

    fun entity(entity: Entity, plugin: Plugin, task: Runnable) =
        entityLater(entity, plugin, 1L, task)

    fun entityLater(entity: Entity, plugin: Plugin, delayTicks: Long, task: Runnable) {
        if (isFolia) {
            // 实体退出时不执行任务，也不把实体操作移到全局线程。
            entity.scheduler.execute(plugin, task, null, delayTicks.coerceAtLeast(1L))
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, task, delayTicks.coerceAtLeast(0L))
        }
    }

    fun interface TaskHandle {
        fun cancel()
    }
}
