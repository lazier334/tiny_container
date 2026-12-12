// LocalNetworkAccess.kt -- This file is part of tiny_container (tc417 mod).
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

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Android 17（API 37）起，应用访问局域网中的设备（包括“接受传入的 TCP 连接”，
 * 即容器里的 sshd / web 服务）需要运行时权限 ACCESS_LOCAL_NETWORK。
 *
 * 该权限属于 NEARBY_DEVICES 权限组，系统会以“附近的设备 / 本地网络”的授权框展示。
 * targetSdk >= 37 的应用默认被屏蔽，必须声明且由用户授予。
 *
 * 容器进程通过 proot 拉起，和本应用共用同一个 UID，所以只要本应用拿到权限，
 * 容器内的服务即可被局域网其他设备访问。
 */
object LocalNetworkAccess {

    /** ACCESS_LOCAL_NETWORK 从 Android 17（API 37）开始生效。 */
    const val MIN_SDK = 37

    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    /** 是否位于会强制执行本地网络保护的 Android 版本上。 */
    fun isRequired(): Boolean = Build.VERSION.SDK_INT >= MIN_SDK

    /** 权限是否已授予。低于 Android 17 的版本视为无需该权限，直接返回 true。 */
    fun isGranted(context: Context): Boolean {
        if (!isRequired()) return true
        return ContextCompat.checkSelfPermission(context, PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** 系统是否会再次展示授权框（用于判断“拒绝且不再询问”）。 */
    fun shouldShowRationale(activity: Activity): Boolean {
        if (!isRequired()) return false
        return ActivityCompat.shouldShowRequestPermissionRationale(activity, PERMISSION)
    }

    /** 打开本应用的系统设置页，便于用户手动开启“附近的设备 / 本地网络”权限。 */
    fun openAppSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
