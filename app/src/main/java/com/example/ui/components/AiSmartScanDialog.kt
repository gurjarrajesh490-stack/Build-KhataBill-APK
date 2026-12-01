package com.example.ui.components

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.R
import com.example.model.Invoice
import kotlinx.coroutines.launch
import java.io.File

/**
 * Reusable dialog for "✨ AI Auto-Fill from Photo / Text".
 * Supports capturing/uploading a weighbridge (dharamkanta) slip or old bill photo
 * OR pasting WhatsApp order text in English, Hindi, or Hinglish.
 */
@Composable
fun AiSmartScanDialog(
    onDismiss: () -> Unit,
    onScanImage: suspend (Uri) -> Result<Invoice>,
    onScanText: suspend (String) -> Result<Invoice>,
    onExtracted: (Invoice) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pastedText by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun handleScanResult(result: Result<Invoice>) {
        scanning = false
        statusText = ""
        result.onSuccess { extracted ->
            errorText = null
            onExtracted(extracted)
        }.onFailure { err ->
            errorText = err.localizedMessage ?: "Could not extract details. Try a clearer photo or text."
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                scope.launch {
                    scanning = true
                    errorText = null
                    statusText = "Reading weighbridge slip / bill photo with AI..."
                    handleScanResult(onScanImage(uri))
                }
            }
        },
    )

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { captured ->
            val uri = pendingCameraUri
            if (captured && uri != null) {
                scope.launch {
                    scanning = true
                    errorText = null
                    statusText = "Analyzing captured photo with AI..."
                    handleScanResult(onScanImage(uri))
                }
            }
        },
    )

    AlertDialog(
        onDismissRequest = { if (!scanning) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.ai_scan_dialog_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.ai_scan_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Photo capture / upload buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            val photoUri = createTempCameraPhotoUri(context)
                            if (photoUri != null) {
                                pendingCameraUri = photoUri
                                cameraLauncher.launch(photoUri)
                            } else {
                                errorText = "Could not open camera storage. Try Gallery instead."
                            }
                        },
                        enabled = !scanning,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ai_scan_camera_button"),
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ai_scan_take_photo), maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !scanning,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ai_scan_gallery_button"),
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ai_scan_pick_photo), maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f))
                    Text(
                        text = "OR PASTE ORDER TEXT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f))
                }

                OutlinedTextField(
                    value = pastedText,
                    onValueChange = {
                        pastedText = it
                        if (errorText != null) errorText = null
                    },
                    enabled = !scanning,
                    label = { Text(stringResource(R.string.ai_scan_text_label)) },
                    placeholder = { Text(stringResource(R.string.ai_scan_text_placeholder)) },
                    minLines = 4,
                    maxLines = 7,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_scan_text_input"),
                )

                if (scanning) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = statusText.ifBlank { "Extracting invoice fields..." },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                if (errorText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = errorText!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val text = pastedText.trim()
                    if (text.isEmpty()) {
                        errorText = "Paste WhatsApp order text or pick/capture a slip photo above."
                        return@Button
                    }
                    scope.launch {
                        scanning = true
                        errorText = null
                        statusText = "Extracting party, vehicle, weight & rate with AI..."
                        handleScanResult(onScanText(text))
                    }
                },
                enabled = !scanning && pastedText.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("ai_scan_extract_text_button"),
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ai_scan_extract_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !scanning,
                modifier = Modifier.testTag("ai_scan_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}

private fun createTempCameraPhotoUri(context: Context): Uri? = runCatching {
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val photoFile = File(exportDir, "smart_scan_${System.currentTimeMillis()}.jpg")
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
}.getOrNull()
