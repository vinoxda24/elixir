package com.elixir.ai.ui

import androidx.compose.material3.Icon

import androidx.compose.foundation.layout.size

import androidx.compose.ui.res.painterResource

import com.elixir.ai.R

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Layar perizinan saat fresh install (notifikasi, baterai, kamera, media).
 * Gaya Kaca Elegan; fungsi sama seperti dialog lama.
 */
@Composable
fun PermissionsOnboardingDialog(
    notificationGranted: Boolean,
    onRequestNotifications: () -> Unit,
    batteryExempt: Boolean,
    onRequestBattery: () -> Unit,
    cameraGranted: Boolean,
    onRequestCamera: () -> Unit,
    mediaGranted: Boolean,
    onRequestMedia: () -> Unit,
    onContinue: () -> Unit,
) {
    val p = NfdColors
    AlertDialog(
        onDismissRequest = {},
        containerColor = p.solidSurface,
        modifier = Modifier.border(1.dp, p.edgeSoft, RoundedCornerShape(16.dp)),
        title = {
            Text(
                "Izin aplikasi",
                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                fontSize = 21.sp, color = p.ink,
            )
        },
        text = {
            Column {
                Text(
                    "Elixir butuh beberapa izin supaya rotasi, notifikasi, dan lampiran berjalan:",
                    fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.inkSoft, lineHeight = 22.sp,
                )
                Spacer(modifier = Modifier.height(16.dp))
                PermissionRow(
                    label = "Notifikasi",
                    desc = "Pemberitahuan balasan grup & rotasi.",
                    granted = notificationGranted,
                    onRequest = onRequestNotifications,
                )
                PermissionRow(
                    label = "Baterai",
                    desc = "Berjalan di latar belakang saat rotasi.",
                    granted = batteryExempt,
                    onRequest = onRequestBattery,
                )
                PermissionRow(
                    label = "Kamera",
                    desc = "Foto langsung untuk lampiran grup.",
                    granted = cameraGranted,
                    onRequest = onRequestCamera,
                )
                PermissionRow(
                    label = "Media",
                    desc = "Memilih foto/video/file dari HP.",
                    granted = mediaGranted,
                    onRequest = onRequestMedia,
                )
            }
        },
        confirmButton = {
            NfdButton(text = "Lanjutkan", solid = true, onClick = onContinue)
        },
    )
}

@Composable
private fun PermissionRow(
    label: String,
    desc: String,
    granted: Boolean,
    onRequest: () -> Unit,
) {
    val p = NfdColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp, color = p.ink,
            )
            Text(
                text = desc,
                fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        if (granted) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_check),
                    contentDescription = null, tint = p.ok,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "Aktif",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = p.ok,
                )
            }
        } else {
            NfdButton(text = "Izinkan", onClick = onRequest)
        }
    }
}
