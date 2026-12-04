package com.pixiv.reader.core.common.security

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.os.Build

/** 检测当前设备是否已配置生物识别或锁屏凭据，开启应用锁前调用以防无凭据设备自锁。 */
object DeviceAuthSupport {

    fun isAvailable(context: Context): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java)
            if (bm != null) {
                val result = bm.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
                if (result == BiometricManager.BIOMETRIC_SUCCESS) return true
            }
        }
        return keyguard?.isDeviceSecure == true
    }
}
