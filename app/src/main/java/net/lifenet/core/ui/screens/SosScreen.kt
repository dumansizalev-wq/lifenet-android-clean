package net.lifenet.core.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.lifenet.core.R
import net.lifenet.core.ui.components.GlassCard
import net.lifenet.core.ui.theme.*

private data class SmsEgressAction(
    val name: String,
    val phone: String,
    val intent: Intent
)

@Composable
fun SosScreen(viewModel: net.lifenet.core.ui.viewmodel.DashboardViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptic = remember { net.lifenet.core.utils.HapticHelper(context) }
    val scope = rememberCoroutineScope()
    val emergencyContacts by viewModel.emergencyManager.emergencyContacts.collectAsState()

    val location by viewModel.currentLocation.observeAsState()
    val latitude = location?.let { String.format("%.4f\u00B0 N", it.lat) } ?: stringResource(R.string.location_gps_acquiring)
    val longitude = location?.let { String.format("%.4f\u00B0 E", it.lon) } ?: stringResource(R.string.location_gps_acquiring)
    val address by viewModel.currentAddress.observeAsState(stringResource(R.string.location_waiting))

    var showMenu by remember { mutableStateOf(false) }
    var showManagementDialog by remember { mutableStateOf(false) }
    var showSosConfirmation by remember { mutableStateOf(false) }
    var showEgressActions by remember { mutableStateOf(false) }
    var egressSummary by remember { mutableStateOf("") }
    var egressMessage by remember { mutableStateOf("") }
    var egressSmsActions by remember { mutableStateOf<List<SmsEgressAction>>(emptyList()) }
    var isPressed by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopEnd) {
            net.lifenet.core.ui.components.CrystalIconButton(
                onClick = { showMenu = true }
            ) {
                Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = CyanNeon)
            }

            if (showMenu) {
                androidx.compose.ui.window.Dialog(onDismissRequest = { showMenu = false }) {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .wrapContentHeight(),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showManagementDialog = true
                                        showMenu = false
                                    }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Contacts, contentDescription = null, tint = CyanNeon, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(stringResource(R.string.sos_manage_contacts), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        if (showManagementDialog) {
            EmergencyManagementDialog(
                viewModel = viewModel,
                onDismiss = { showManagementDialog = false }
            )
        }

        if (showSosConfirmation) {
            AlertDialog(
                onDismissRequest = { showSosConfirmation = false },
                title = { Text(stringResource(R.string.sos_confirmation_title), color = AlertRed, fontWeight = FontWeight.Bold) },
                text = { Text(stringResource(R.string.sos_confirmation_text), color = Color.White) },
                containerColor = GalaxyBlack,
                confirmButton = {
                    Button(
                        onClick = {
                            showSosConfirmation = false
                            viewModel.performSosTrigger { success, msg ->
                                Handler(Looper.getMainLooper()).post {
                                    val sosMessage = buildSmsMessage(context, latitude, longitude, address)
                                    val intents = viewModel.emergencyManager.prepareSmsIntents(sosMessage)
                                    val contactByPhone = emergencyContacts.associateBy { normalizePhoneForMatch(it.phoneNumber) }

                                    egressSmsActions = intents.map { smsIntent ->
                                        val rawPhone = smsIntent.data?.schemeSpecificPart.orEmpty()
                                        val contact = contactByPhone[normalizePhoneForMatch(rawPhone)]
                                        SmsEgressAction(
                                            name = contact?.name ?: context.getString(R.string.unknown_device),
                                            phone = rawPhone,
                                            intent = smsIntent
                                        )
                                    }

                                    egressMessage = sosMessage
                                    egressSummary = if (success) msg else context.getString(R.string.error_prefix) + msg
                                    showEgressActions = true
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AlertRed)
                    ) {
                        Text(stringResource(R.string.sos_confirm_send), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSosConfirmation = false }) {
                        Text(stringResource(R.string.cancel), color = Color.White)
                    }
                }
            )
        }

        if (showEgressActions) {
            AlertDialog(
                onDismissRequest = { showEgressActions = false },
                title = { Text(stringResource(R.string.sos_egress_actions_title), color = AlertRed, fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(egressSummary, color = Color.White, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(stringResource(R.string.sos_egress_message_preview), color = CyanNeon, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(egressMessage, color = Color.White, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    })
                                } catch (e: Exception) {
                                    android.widget.Toast.makeText(context, context.getString(R.string.sos_egress_dialer_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = AlertRed)
                        ) {
                            Text(stringResource(R.string.sos_egress_open_112_dialer), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        egressSmsActions.forEach { action ->
                            Button(
                                onClick = {
                                    try {
                                        context.startActivity(action.intent)
                                    } catch (e: Exception) {
                                        android.widget.Toast.makeText(context, context.getString(R.string.sos_egress_sms_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = CyanNeon)
                            ) {
                                Text(stringResource(R.string.sos_egress_open_sms, action.name, action.phone), color = GalaxyBlack)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        if (egressSmsActions.isEmpty()) {
                            Text(stringResource(R.string.sos_egress_no_sms_targets), color = TextGray, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        OutlinedButton(
                            onClick = {
                                copyToClipboard(context, context.getString(R.string.sos_egress_clipboard_label), egressMessage)
                                android.widget.Toast.makeText(context, context.getString(R.string.toast_copied), android.widget.Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.sos_egress_copy_message))
                        }
                    }
                },
                containerColor = GalaxyBlack,
                confirmButton = {
                    TextButton(onClick = { showEgressActions = false }) {
                        Text(stringResource(R.string.close), color = Color.White)
                    }
                }
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GlassBox(modifier = Modifier.padding(top = 12.dp, bottom = 32.dp)) {
                Column(
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = address,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "$latitude, $longitude", color = CyanNeon, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            val scale by animateFloatAsState(
                targetValue = if (isPressed) 0.90f else 1f,
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = 0.4f,
                    stiffness = 400f
                ),
                label = "button_scale"
            )

            Box(
                modifier = Modifier
                    .size(240.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                isPressed = true
                                progress = 0f
                                haptic.startContinuousVibration(120)
                                val startTime = System.currentTimeMillis()

                                val progressJob = scope.launch {
                                    while (true) {
                                        val elapsed = System.currentTimeMillis() - startTime
                                        progress = (elapsed / 2000f).coerceIn(0f, 1.1f)
                                        if (progress >= 1f) break
                                        delay(16)
                                    }
                                }

                                try {
                                    awaitRelease()
                                } finally {
                                    progressJob.cancel()
                                    haptic.stopVibration()
                                    isPressed = false
                                    if (progress >= 1f) {
                                        haptic.performClickFeedback()
                                        showSosConfirmation = true
                                    }
                                    progress = 0f
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.sos_button_clean),
                    contentDescription = "SOS Button",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
                if (isPressed) {
                    CircularProgressIndicator(
                        progress = progress.coerceIn(0f, 1f),
                        modifier = Modifier.size(210.dp),
                        color = Color.White,
                        strokeWidth = 6.dp
                    )
                }
            }
        }
    }
}

private fun buildSmsMessage(context: Context, lat: String, lon: String, addr: String): String {
    val header = context.getString(R.string.emergency_sos_header)
    val locLabel = context.getString(R.string.emergency_location_label)
    val addrLabel = context.getString(R.string.emergency_address_label)
    val mapLabel = context.getString(R.string.emergency_map_label)

    val cleanLat = extractNumericCoordinate(lat)
    val cleanLon = extractNumericCoordinate(lon)
    val mapsUrl = "https://www.google.com/maps?q=$cleanLat,$cleanLon"

    return buildString {
        append(header)
        append("\n\n")
        append("$locLabel: $lat, $lon")
        append("\n")
        append("$addrLabel: $addr")
        append("\n")
        append("$mapLabel: $mapsUrl")
    }
}

private fun extractNumericCoordinate(value: String): String {
    val filtered = value.filter { it.isDigit() || it in "+-." }
    return filtered.ifBlank { "0.0" }
}

private fun normalizePhoneForMatch(value: String): String {
    return value.filter { it.isDigit() || it == '+' }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

// Reuse existing dialogs
@Composable
fun EmergencyManagementDialog(
    viewModel: net.lifenet.core.ui.viewmodel.DashboardViewModel,
    onDismiss: () -> Unit
) {
    val contacts by viewModel.emergencyManager.emergencyContacts.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    
    var showAddDialog by remember { mutableStateOf(false) }
    var contactToEdit by remember { mutableStateOf<net.lifenet.core.emergency.EmergencyContact?>(null) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact(),
        onResult = { uri ->
            uri?.let { extractContact(context, it) { name, phone -> 
                viewModel.addEmergencyContact(name, phone)
            } }
        }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sos_contacts_title), color = Color.White) },
        containerColor = DeepViolet,
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                contacts.forEach { contact ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(contact.name, color = Color.White, fontWeight = FontWeight.Bold)
                            Text(contact.phoneNumber, color = TextGray, fontSize = 12.sp)
                        }
                        IconButton(onClick = { contactToEdit = contact }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit), tint = CyanNeon)
                        }
                        IconButton(onClick = { viewModel.deleteEmergencyContact(contact.phoneNumber) }) {
                            Icon(Icons.Default.Info, contentDescription = stringResource(R.string.delete), tint = AlertRed)
                        }
                    }
                    Divider(color = Color.White.copy(alpha = 0.1f))
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Button(
                    onClick = { contactPickerLauncher.launch(null) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanNeon)
                ) {
                    Icon(Icons.Default.Contacts, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.sos_add_from_contacts), color = GalaxyBlack)
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Button(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.1f))
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.sos_add_manual), color = Color.White)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close), color = CyanNeon)
            }
        }
    )

    if (showAddDialog || contactToEdit != null) {
        AddEditContactDialog(
            contact = contactToEdit,
            onDismiss = { 
                showAddDialog = false
                contactToEdit = null
            },
            onConfirm = { name, phone, key ->
                if (contactToEdit != null) {
                    viewModel.editEmergencyContact(contactToEdit!!.phoneNumber, name, phone, key)
                } else {
                    viewModel.addEmergencyContact(name, phone, key)
                }
                showAddDialog = false
                contactToEdit = null
            }
        )
    }
}

@Composable
fun AddEditContactDialog(
    contact: net.lifenet.core.emergency.EmergencyContact? = null,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(contact?.name ?: "") }
    var phone by remember { mutableStateOf(contact?.phoneNumber ?: "") }
    var key by remember { mutableStateOf(contact?.publicKey ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (contact != null) stringResource(R.string.sos_edit_contact) else stringResource(R.string.sos_add_contact), color = Color.White) },
        containerColor = DeepViolet,
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.home_name)) },
                    colors = TextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(stringResource(R.string.phone_label)) },
                    colors = TextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text(stringResource(R.string.sos_lifenet_key_optional)) },
                    colors = TextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name, phone, key) }) {
                Text(stringResource(R.string.save), color = CyanNeon)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = Color.White)
            }
        }
    )
}

private fun extractContact(context: android.content.Context, uri: Uri, onResult: (String, String) -> Unit) {
    val cursor = context.contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val nameIndex = it.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
            val name = if (nameIndex >= 0) it.getString(nameIndex) ?: context.getString(R.string.unknown_device) else context.getString(R.string.unknown_device)
            val idIndex = it.getColumnIndex(ContactsContract.Contacts._ID)
            val id = if (idIndex >= 0) it.getString(idIndex) else null
            
            if (id != null) {
                val phoneCursor = context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    null,
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = ?",
                    arrayOf(id),
                    null
                )
                phoneCursor?.use { pCursor ->
                    if (pCursor.moveToFirst()) { 
                        val phoneIndex = pCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        val phone = if (phoneIndex >= 0) pCursor.getString(phoneIndex) ?: "" else ""
                        onResult(name, phone)
                    }
                }
            }
        }
    }
}

@Composable
fun GlassBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .background(
                color = Color.White.copy(alpha = 0.05f),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.1f),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
            )
            .padding(1.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

