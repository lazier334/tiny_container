// ContainerProcessCleaner.kt -- This file is part of tiny_container (tc417 mod).
//
// Copyright (C) 2026 Caten Hu
//
// Tiny Container is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published
// by the Free Software Foundation, either version 3 of the License,
// or any later version.
//
// Tiny Container is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty
// of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
// See the GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see http://www.gnu.org/licenses/.

package com.fct.tc417.ui.misc

import android.content.Context
import android.system.Os
import android.system.OsConstants
import com.fct.tc417.TinyAudio
import com.fct.tc417.TinyIpp
import com.fct.tc417.TinyMicrophone
import com.fct.tc417.TinyStorage
import java.io.File

/**
 * 强制停止容器：杀掉容器进程组，并兜底清理仍属于该容器的残留进程。
 *
 * 背景：用户直接在容器终端里 `exit` 时，proot 自己退出了，但它拉起的
 * sshd / web 服务 / 其他后台进程不会跟着退出；下次启动容器时旧进程仍占着
 * 端口，表现为"容器起不来"。此时在容器管理页点"强制停止"即可清理干净。
 *
 * 清理依据（按可靠性排序）：
 * 1. 启动容器时记录的进程组 pgid —— proot 是进程组组长，容器内进程默认继承该组；
 * 2. /proc 扫描兜底 —— 同 UID、命令行里带容器目录的进程（能覆盖换了进程组的情形）。
 */
object ContainerProcessCleaner {

    private const val PREFS = "tc4"
    private const val KEY_PGID = "container_pgid_"
    private const val KEY_PGID_TIME = "container_pgid_time_"
    private const val MAX_PGID_AGE_MS = 7L * 24 * 60 * 60 * 1000

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 启动容器后记录它的进程组，供"强制停止"和"退出容器"使用。 */
    fun recordProcessGroup(context: Context, code: String, pgid: Int) {
        if (pgid <= 0) return
        prefs(context).edit()
            .putInt(KEY_PGID + code, pgid)
            .putLong(KEY_PGID_TIME + code, System.currentTimeMillis())
            .apply()
    }

    fun clearProcessGroup(context: Context, code: String) {
        prefs(context).edit()
            .remove(KEY_PGID + code)
            .remove(KEY_PGID_TIME + code)
            .apply()
    }

    /**
     * 只按记录的进程组杀，不扫描 /proc。
     * 适合"退出容器"这种追求快速、不希望明显阻塞的路径。
     *
     * @return 是否真的发出了信号。
     */
    fun killRecordedGroup(context: Context, code: String): Boolean {
        val pgid = prefs(context).getInt(KEY_PGID + code, -1)
        val time = prefs(context).getLong(KEY_PGID_TIME + code, 0L)
        if (!isUsablePgid(pgid, time)) return false
        return runCatching { Os.kill(-pgid, OsConstants.SIGKILL) }.isSuccess
    }

    /**
     * 强制停止整个容器：进程组 + /proc 兜底扫描 + 停止 App 侧的功能服务。
     *
     * 只应在后台线程调用。
     *
     * @return 实际被杀掉的进程数量。
     */
    fun forceStop(context: Context, code: String): Int {
        val app = context.applicationContext
        val containerDir = File(app.dataDir, code).absolutePath
        val myUid = android.os.Process.myUid()
        val myPid = android.os.Process.myPid()

        var killed = 0

        val pgid = prefs(app).getInt(KEY_PGID + code, -1)
        val pgidTime = prefs(app).getLong(KEY_PGID_TIME + code, 0L)
        if (isUsablePgid(pgid, pgidTime)) {
            // 先礼后兵：SIGTERM 让 sshd / web 服务有机会收尾，随后 SIGKILL 兜底
            runCatching { Os.kill(-pgid, OsConstants.SIGTERM) }
            Thread.sleep(250)
            if (isGroupAlive(pgid)) {
                runCatching { Os.kill(-pgid, OsConstants.SIGKILL) }
            }
            killed++
        }

        killed += killProcessesInContainerDir(containerDir, myUid, myPid)

        clearProcessGroup(app, code)

        // 复位 App 侧状态：音频/麦克风/打印/存储监控 + 终端会话 + 启动脚本
        runCatching { TinyAudio.stop() }
        runCatching { TinyMicrophone.stop() }
        runCatching { TinyIpp.stop() }
        runCatching { TinyStorage.stop() }
        runCatching { Global.terminalSession?.finishIfRunning() }
        runCatching { File(app.filesDir, "boot_$code.sh").delete() }

        return killed
    }

    private fun isUsablePgid(pgid: Int, recordedAt: Long): Boolean {
        if (pgid <= 1) return false
        if (pgid == android.os.Process.myPid()) return false
        // 避免重启设备后 pgid 被复用：只信任最近记录的值
        return System.currentTimeMillis() - recordedAt in 0..MAX_PGID_AGE_MS
    }

    private fun isGroupAlive(pgid: Int): Boolean =
        runCatching { Os.kill(-pgid, 0) }.isSuccess

    /**
     * 扫描 /proc，杀掉同 UID 且命令行里带容器目录的进程。
     * 覆盖那些自己 setsid 换了进程组、从而逃过进程组清理的守护进程；
     * 命中时优先按它自己的进程组杀，连带把同一组的子进程一起带走。
     */
    private fun killProcessesInContainerDir(
        containerDir: String,
        myUid: Int,
        myPid: Int
    ): Int {
        val entries = File("/proc").listFiles() ?: return 0
        val myPgid = readPgid(File("/proc/self"))
        var killed = 0
        for (entry in entries) {
            val pid = entry.name.toIntOrNull() ?: continue
            if (pid <= 1 || pid == myPid) continue
            if (readUid(entry) != myUid) continue

            val cmdline = readCmdline(entry)
            if (!cmdline.contains(containerDir)) continue

            val pgid = readPgid(entry)
            if (pgid != null && pgid > 1 && pgid != myPgid) {
                runCatching { Os.kill(-pgid, OsConstants.SIGKILL) }
            }
            if (runCatching { Os.kill(pid, OsConstants.SIGKILL) }.isSuccess) {
                killed++
            }
        }
        return killed
    }

    /** 读取进程的进程组 id（/proc/<pid>/stat 的第 5 个字段）。 */
    private fun readPgid(pidDir: File): Int? = runCatching {
        val stat = File(pidDir, "stat").readText()
        val fields = stat.substring(stat.lastIndexOf(')') + 2).split(' ')
        fields.getOrNull(2)?.toIntOrNull()
    }.getOrNull()

    private fun readUid(pidDir: File): Int? = runCatching {
        File(pidDir, "status").useLines { lines ->
            lines.firstOrNull { it.startsWith("Uid:") }
                ?.trim()
                ?.split(Regex("\\s+"))
                ?.getOrNull(1)
                ?.toIntOrNull()
        }
    }.getOrNull()

    private fun readCmdline(pidDir: File): String = runCatching {
        File(pidDir, "cmdline")
            .readBytes()
            .toString(Charsets.UTF_8)
            .replace('\u0000', ' ')
    }.getOrDefault("")
}
