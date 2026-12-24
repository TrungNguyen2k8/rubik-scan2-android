package com.rubikscan2.ui.updater

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rubikscan2.ui.theme.SolvedGreen
import com.rubikscan2.ui.theme.TextMuted
import com.rubikscan2.updater.DownloadState
import com.rubikscan2.updater.UpdateInfo

@Composable
fun UpdateDialog(
    info: UpdateInfo,
    currentVersion: String,
    downloadState: DownloadState,
    onStartDownload: () -> Unit,
    onGrantPermission: () -> Unit,
    onInstallReady: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sizeMb = if (info.apkSizeBytes > 0L) "%.1f MB".format(info.apkSizeBytes / 1_048_576f) else "APK"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Có bản cập nhật ${info.tagName}", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Phiên bản hiện tại: v$currentVersion → Mới: ${info.tagName} ($sizeMb)",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = info.releaseNotes,
                    fontSize = 13.sp,
                    color = Color.White,
                )
                Spacer(Modifier.height(12.dp))

                when (downloadState) {
                    is DownloadState.Downloading -> {
                        LinearProgressIndicator(
                            progress = { downloadState.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Đang tải ${(downloadState.progress * 100).toInt()}%...",
                            fontSize = 11.sp,
                            color = TextMuted,
                        )
                    }
                    DownloadState.Verifying -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text("Đang kiểm tra chữ ký toàn vẹn SHA-256...", fontSize = 11.sp, color = TextMuted)
                    }
                    is DownloadState.NeedsInstallPermission -> {
                        Text(
                            text = "Cần bật quyền \"Cài đặt ứng dụng không rõ nguồn gốc\" cho RubikScan2 để cài đè bản cập nhật.",
                            fontSize = 12.sp,
                            color = Color(0xFFFCD34D),
                        )
                    }
                    is DownloadState.Error -> {
                        Text(
                            text = downloadState.messageVi,
                            fontSize = 12.sp,
                            color = Color(0xFFFCA5A5),
                        )
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (downloadState) {
                is DownloadState.ReadyToInstall -> {
                    Button(onClick = onInstallReady, colors = ButtonDefaults.buttonColors(containerColor = SolvedGreen)) {
                        Text("Cài đặt ngay")
                    }
                }
                is DownloadState.NeedsInstallPermission -> {
                    Button(onClick = onGrantPermission) {
                        Text("Mở cài đặt quyền")
                    }
                }
                is DownloadState.Downloading, DownloadState.Verifying -> {
                    Button(onClick = {}, enabled = false) {
                        Text("Đang xử lý...")
                    }
                }
                else -> {
                    Button(onClick = onStartDownload, colors = ButtonDefaults.buttonColors(containerColor = SolvedGreen)) {
                        Text("Tải & Cập nhật")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Để sau")
            }
        },
    )
}
