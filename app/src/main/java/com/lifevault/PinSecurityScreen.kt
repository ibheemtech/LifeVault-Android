package com.lifevault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun PinSecurityScreen(
    setup: Boolean,
    biometricAvailable: Boolean,
    biometricEnabled: Boolean,
    remainingLockMillis: Long,
    configuredPinLength: Int,
    onPinCreated: (String, Boolean) -> Unit,
    onPinVerified: (String) -> Boolean,
    onBiometric: () -> Unit,
    onLogout: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var length by remember { mutableIntStateOf(6) }
    var useBiometric by remember { mutableStateOf(biometricEnabled || biometricAvailable) }
    var message by remember { mutableStateOf(if (setup) "Create a PIN to protect your LifeVault." else "Your vault is locked. Enter your PIN to continue.") }
    Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Surface(shape = RoundedCornerShape(22.dp), color = Color(0xFF283A70)) {
            Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.padding(18.dp).size(34.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(if (setup) "Secure your LifeVault" else "Welcome back", color = Color.White,
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(7.dp))
        Text(if (setup) "Choose a 4-digit or 6-digit security PIN." else "Your vault is locked. Enter your PIN to continue.", color = Color(0xFFA6B2C8))
        Spacer(Modifier.height(24.dp))
        if (setup) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(selected = length == 4, onClick = { length = 4; pin = ""; confirm = "" }, label = { Text("4 digits") })
            FilterChip(selected = length == 6, onClick = { length = 6; pin = ""; confirm = "" }, label = { Text("6 digits (recommended)") })
        }
        OutlinedTextField(pin, { if (it.length <= (if (setup) length else configuredPinLength) && it.all(Char::isDigit)) pin = it },
            label = { Text(if (setup) "New PIN" else "Security PIN") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth())
        if (setup) {
            OutlinedTextField(confirm, { if (it.length <= length && it.all(Char::isDigit)) confirm = it },
                label = { Text("Confirm PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
            if (biometricAvailable) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = useBiometric, onCheckedChange = { useBiometric = it })
                Text("Enable fingerprint / biometric unlock", color = Color(0xFFD7DEED))
            }
        } else if (biometricAvailable && biometricEnabled) {
            OutlinedButton(onClick = onBiometric, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Fingerprint, null); Spacer(Modifier.width(8.dp)); Text("Unlock with biometrics")
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            if (setup) when {
                pin.length != length -> message = "Your PIN must contain exactly $length digits."
                pin != confirm -> message = "The PINs do not match."
                else -> onPinCreated(pin, useBiometric)
            } else if (!onPinVerified(pin)) message = "Incorrect PIN. Please try again."
        }, enabled = if (setup) pin.length == length && confirm.length == length else pin.length == configuredPinLength && remainingLockMillis <= 0,
            modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(if (setup) "Create secure PIN" else "Unlock LifeVault") }
        if (!setup && remainingLockMillis > 0)
            Text("Too many incorrect attempts. Try again in ${(remainingLockMillis + 999) / 1000} seconds.", color = Color(0xFFFFA2A2))
        Text(message, color = Color(0xFFA6B2C8), modifier = Modifier.padding(top = 12.dp))
        TextButton(onClick = onLogout) { Text("Sign out and use email/password") }
        Text("Your PIN is protected locally and is never sent to the server.", color = Color(0xFF8996AE),
            style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
    }
}
