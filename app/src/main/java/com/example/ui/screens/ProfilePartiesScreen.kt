package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BusinessProfile
import com.example.model.InvoiceTemplate
import com.example.model.Party
import com.example.model.PartyType
import com.example.model.UiState
import java.io.ByteArrayOutputStream

@Composable
fun ProfilePartiesScreen(
    profileState: UiState<BusinessProfile?>,
    partiesState: UiState<List<Party>>,
    userEmail: String,
    isCloudSignedIn: Boolean = false,
    isSigningIn: Boolean = false,
    busy: Boolean,
    aiSmartScanEnabled: Boolean = true,
    onToggleAiSmartScan: (Boolean) -> Unit = {},
    onQuickTriggerAiScan: () -> Unit = {},
    onOpenBulkUpload: () -> Unit = {},
    onOpenBulkPdfExport: () -> Unit = {},
    onSaveProfile: (BusinessProfile) -> Unit,
    onSaveParty: (Party) -> Unit,
    onDeleteParty: (String) -> Unit,
    onSignInWithGoogle: () -> Unit = {},
    onSignOut: () -> Unit,
    onBackupData: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onOpenTemplates: () -> Unit = {},
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) } // 0 = Business Profile, 1 = Parties
    val currentProfile = (profileState as? UiState.Success)?.data
    val parties = (partiesState as? UiState.Success)?.data ?: emptyList()

    var companyName by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("Rajasthan") }
    var email by remember { mutableStateOf("") }
    var gstin by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var bankName by remember { mutableStateOf("") }
    var accountNo by remember { mutableStateOf("") }
    var ifscCode by remember { mutableStateOf("") }
    var panNo by remember { mutableStateOf("") }
    var declaration by remember { mutableStateOf(BusinessProfile.DEFAULT_DECLARATION) }
    var signatoryName by remember { mutableStateOf("Authorised Signatory") }
    var invoicePrefix by remember { mutableStateOf("") }
    var nextInvoiceText by remember { mutableStateOf("1001") }
    var logoBase64 by remember { mutableStateOf("") }
    var signatureBase64 by remember { mutableStateOf("") }
    var lastSyncedKey by remember { mutableStateOf("") }

    LaunchedEffect(currentProfile) {
        val syncKey = currentProfile?.let {
            "${it.updatedAt?.seconds ?: 0}:${it.nextInvoiceNumber}:${it.companyName}"
        } ?: ""
        if (currentProfile != null && syncKey != lastSyncedKey) {
            companyName = currentProfile.companyName
            address = currentProfile.address
            city = currentProfile.city
            state = currentProfile.state.ifBlank { "Rajasthan" }
            email = currentProfile.email
            gstin = currentProfile.gstin
            mobile = currentProfile.mobile
            bankName = currentProfile.bankName
            accountNo = currentProfile.accountNo
            ifscCode = currentProfile.ifscCode
            panNo = currentProfile.panNo
            declaration = currentProfile.declaration.ifBlank { BusinessProfile.DEFAULT_DECLARATION }
            signatoryName = currentProfile.signatoryName.ifBlank { "Authorised Signatory" }
            invoicePrefix = currentProfile.invoicePrefix
            nextInvoiceText = currentProfile.nextInvoiceNumber.toString()
            logoBase64 = currentProfile.logoBase64
            signatureBase64 = currentProfile.signatureBase64
            lastSyncedKey = syncKey
        }
    }

    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                encodeCompressedImageBase64(context, uri, maxSize = 240)?.let { logoBase64 = it }
            }
        },
    )

    val signaturePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                encodeCompressedImageBase64(context, uri, maxSize = 280)?.let { signatureBase64 = it }
            }
        },
    )

    var showPartyDialog by remember { mutableStateOf(false) }
    var editingParty by remember { mutableStateOf<Party?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Settings & Parties", style = MaterialTheme.typography.headlineSmall)
                    if (isCloudSignedIn && userEmail.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = "Signed in with Google",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.offline_mode_badge),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                if (isCloudSignedIn) {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out or switch Google account", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                } else {
                    Button(
                        onClick = onSignInWithGoogle,
                        enabled = !isSigningIn,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("settings_google_login_button"),
                    ) {
                        if (isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Signing in...")
                        } else {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_login_with_google))
                        }
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Filled.Business, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("profile_tab_company"),
                ) {
                    Text("Company Profile")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Filled.People, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("profile_tab_parties"),
                ) {
                    Text("Parties (${parties.size})")
                }
            }
        }

        if (selectedTab == 0) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // SECTION A — Cloud/Offline Backup & Restore
                Text(
                    text = stringResource(R.string.settings_section_a_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_backup_restore_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.backup_section_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.backup_section_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onBackupData,
                                enabled = !busy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_backup_data_button"),
                            ) {
                                Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_backup_data), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onRestoreBackup,
                                enabled = !busy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_restore_backup_button"),
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_restore_backup), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // SECTION B — AI Smart Scan Settings & Quick Trigger + Bulk Tools
                Text(
                    text = stringResource(R.string.settings_section_b_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_ai_scan_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.ai_scan_toggle_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.ai_scan_toggle_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = aiSmartScanEnabled,
                                onCheckedChange = onToggleAiSmartScan,
                                modifier = Modifier.testTag("settings_ai_scan_toggle"),
                            )
                        }

                        Button(
                            onClick = onQuickTriggerAiScan,
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_ai_quick_trigger_button"),
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.ai_scan_button_label),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onOpenBulkPdfExport,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_quick_bulk_pdf_button"),
                            ) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Bulk PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onOpenBulkUpload,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_quick_bulk_upload_button"),
                            ) {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Bulk Import", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // SECTION C — Invoice Appearance & Business Profile
                Text(
                    text = stringResource(R.string.settings_section_c_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp),
                )

                // GST Invoice Template Card
                val activeTemplate = InvoiceTemplate.fromRaw(currentProfile?.invoiceTemplate)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_invoice_template_card"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Palette,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.settings_template_card_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = "${activeTemplate.displayName} • ${activeTemplate.tagline}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        FilledTonalButton(
                            onClick = onOpenTemplates,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp).testTag("settings_change_template_button"),
                        ) {
                            Text(stringResource(R.string.settings_template_change_button))
                        }
                    }
                }

                // Logo & Signature Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Company Logo & Authorised Signature", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                decodeBitmapPreview(logoBase64)?.let { bmp ->
                                    Image(bmp, contentDescription = "Company logo", contentScale = ContentScale.Fit, modifier = Modifier.size(64.dp))
                                }
                                OutlinedButton(
                                    onClick = {
                                        logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pick Logo")
                                }
                            }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                decodeBitmapPreview(signatureBase64)?.let { bmp ->
                                    Image(bmp, contentDescription = "Authorised signature", contentScale = ContentScale.Fit, modifier = Modifier.height(64.dp).fillMaxWidth())
                                }
                                OutlinedButton(
                                    onClick = {
                                        signaturePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Filled.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Signature")
                                }
                            }
                        }
                    }
                }

                // Seller Details Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Seller / Firm Details (Printed on Tax Invoice)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        OutlinedTextField(companyName, { companyName = it }, label = { Text("Company Name *") }, placeholder = { Text("e.g., SHREE BALAJI TRANSPORT COMPANY") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("profile_company_name"))
                        OutlinedTextField(address, { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(city, { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(state, { state = it }, label = { Text("State *") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(gstin, { gstin = it.uppercase() }, label = { Text("GSTIN") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(mobile, { mobile = it }, label = { Text("Mobile") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }

                // Bank & PAN Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Bank, PAN & Invoice Numbering", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        OutlinedTextField(bankName, { bankName = it }, label = { Text("Our Bank & Branch") }, placeholder = { Text("ICICI BANK, KOTPUTLI") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(accountNo, { accountNo = it }, label = { Text("Account No.") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(ifscCode, { ifscCode = it.uppercase() }, label = { Text("IFSC Code") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(panNo, { panNo = it.uppercase() }, label = { Text("PAN Card No.") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(invoicePrefix, { invoicePrefix = it }, label = { Text("Invoice Prefix") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(nextInvoiceText, { nextInvoiceText = it.filter { ch -> ch.isDigit() } }, label = { Text("Next Invoice #") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(signatoryName, { signatoryName = it }, label = { Text("Signatory Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(declaration, { declaration = it }, label = { Text("Invoice Declaration") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    }
                }

                Button(
                    onClick = {
                        onSaveProfile(
                            (currentProfile ?: BusinessProfile()).copy(
                                companyName = companyName.trim().ifBlank { "My Business" },
                                address = address.trim(),
                                city = city.trim(),
                                state = state.trim().ifBlank { "Rajasthan" },
                                email = email.trim(),
                                gstin = gstin.trim().uppercase(),
                                mobile = mobile.trim(),
                                bankName = bankName.trim(),
                                accountNo = accountNo.trim(),
                                ifscCode = ifscCode.trim().uppercase(),
                                panNo = panNo.trim().uppercase(),
                                declaration = declaration.trim().ifBlank { BusinessProfile.DEFAULT_DECLARATION },
                                signatoryName = signatoryName.trim().ifBlank { "Authorised Signatory" },
                                invoicePrefix = invoicePrefix.trim(),
                                nextInvoiceNumber = nextInvoiceText.toLongOrNull()?.coerceAtLeast(1L) ?: 1001L,
                                logoBase64 = logoBase64,
                                signatureBase64 = signatureBase64,
                            ),
                        )
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_profile_button"),
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (busy) "Saving..." else "Save Business Profile")
                }
            }
        } else {
            // Parties Directory
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Button(
                        onClick = {
                            editingParty = null
                            showPartyDialog = true
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_party_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Add Buyer / Supplier Party")
                    }
                }

                if (parties.isEmpty()) {
                    item {
                        Text(
                            text = "Save regular buyers, consignees, and suppliers here for 1-tap auto-fill when creating Tax Invoices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else {
                    items(parties, key = { it.id }) { party ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(party.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        StatusChip(party.partyType, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                    if (party.gstin.isNotBlank()) {
                                        Text("GSTIN: ${party.gstin}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(
                                        listOf(party.state, party.mobile).filter { it.isNotBlank() }.joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row {
                                    IconButton(onClick = {
                                        editingParty = party
                                        showPartyDialog = true
                                    }) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit party")
                                    }
                                    IconButton(onClick = { onDeleteParty(party.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete party", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPartyDialog) {
        PartyEditorDialog(
            initial = editingParty,
            onDismiss = { showPartyDialog = false },
            onSave = { party ->
                showPartyDialog = false
                onSaveParty(party)
            },
        )
    }
}

@Composable
private fun PartyEditorDialog(
    initial: Party?,
    onDismiss: () -> Unit,
    onSave: (Party) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var partyType by remember { mutableStateOf(PartyType.fromRaw(initial?.partyType)) }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var cityPin by remember { mutableStateOf(initial?.cityPin ?: "") }
    var state by remember { mutableStateOf(initial?.state ?: "") }
    var gstin by remember { mutableStateOf(initial?.gstin ?: "") }
    var mobile by remember { mutableStateOf(initial?.mobile ?: "") }
    var consigneeName by remember { mutableStateOf(initial?.consigneeName ?: "") }
    var consigneeAddress by remember { mutableStateOf(initial?.consigneeAddress ?: "") }
    var consigneeState by remember { mutableStateOf(initial?.consigneeState ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Party" else "Edit Party") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PartyType.entries.forEach { t ->
                        FilterChip(
                            selected = partyType == t,
                            onClick = { partyType = t },
                            label = { Text(t.name) },
                        )
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Party Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("party_name_input"))
                OutlinedTextField(address, { address = it }, label = { Text("Billing Address") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(cityPin, { cityPin = it }, label = { Text("City & PIN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(state, { state = it }, label = { Text("State") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(mobile, { mobile = it }, label = { Text("Mobile") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(gstin, { gstin = it.uppercase() }, label = { Text("GSTIN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(consigneeName, { consigneeName = it }, label = { Text("Default Consignee (Ship To)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(consigneeAddress, { consigneeAddress = it }, label = { Text("Ship Address") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(consigneeState, { consigneeState = it }, label = { Text("Ship State") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            (initial ?: Party()).copy(
                                name = name.trim(),
                                partyType = partyType.name,
                                address = address.trim(),
                                cityPin = cityPin.trim(),
                                state = state.trim(),
                                gstin = gstin.trim().uppercase(),
                                mobile = mobile.trim(),
                                consigneeName = consigneeName.trim(),
                                consigneeAddress = consigneeAddress.trim(),
                                consigneeState = consigneeState.trim(),
                            ),
                        )
                    }
                },
                modifier = Modifier.testTag("save_party_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun decodeBitmapPreview(base64: String) =
    if (base64.isBlank()) null
    else runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

private fun encodeCompressedImageBase64(context: Context, uri: Uri, maxSize: Int): String? = runCatching {
    val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
    val scale = minOf(maxSize.toFloat() / raw.width, maxSize.toFloat() / raw.height, 1f)
    val scaled = if (scale < 1f) {
        Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
    } else {
        raw
    }
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
    if (scaled !== raw) scaled.recycle()
    raw.recycle()
    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()
