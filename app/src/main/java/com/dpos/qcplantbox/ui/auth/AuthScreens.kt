package com.dpos.qcplantbox.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dpos.qcplantbox.data.local.CachedUserSession
import com.dpos.qcplantbox.data.local.QcReferenceData
import com.dpos.qcplantbox.data.remote.SupabaseClientProvider
import com.dpos.qcplantbox.data.repository.PlantBoxRepository
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    repository: PlantBoxRepository,
    revokedNotice: String?,
    onDismissRevokedNotice: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var isSignUpMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Shield,
            contentDescription = null,
            tint = Color(0xFF1E3A8A),
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "QC Plant Box Monitor",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF111827)
        )
        Text(
            text = QcReferenceData.OFFICIAL_OFFICE_NAME,
            fontSize = 13.sp,
            color = Color(0xFF1E3A8A),
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(20.dp))

        if (!SupabaseClientProvider.isConfigured) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Supabase credentials missing. Add SUPABASE_URL and SUPABASE_ANON_KEY in GitHub Secrets before building APK.",
                    color = Color(0xFF92400E),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        if (!revokedNotice.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = revokedNotice,
                        color = Color(0xFFB91C1C),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    TextButton(onClick = onDismissRevokedNotice) {
                        Text("Dismiss")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isSignUpMode) "Request Team Account" else "Field Team Sign In",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                if (isSignUpMode) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        color = Color(0xFFD32F2F),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Button(
                    onClick = {
                        errorMessage = null
                        if (email.isBlank() || password.length < 6) {
                            errorMessage = "Enter a valid email and password (min 6 characters)."
                            return@Button
                        }
                        if (isSignUpMode && fullName.isBlank()) {
                            errorMessage = "Please enter your full name."
                            return@Button
                        }
                        scope.launch {
                            isLoading = true
                            val result = if (isSignUpMode) {
                                repository.signUp(fullName, email, password)
                            } else {
                                repository.signIn(email, password)
                            }
                            isLoading = false
                            result.onFailure {
                                errorMessage = it.message ?: "Authentication failed."
                            }
                        }
                    },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3A8A)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Text(
                            text = if (isSignUpMode) "Register & Wait for Admin Approval" else "Sign In",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                TextButton(
                    onClick = {
                        isSignUpMode = !isSignUpMode
                        errorMessage = null
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        if (isSignUpMode) "Already have an account? Sign In"
                        else "New field staff? Request access (Admin approval needed)"
                    )
                }
            }
        }
    }
}

@Composable
fun PendingApprovalScreen(
    session: CachedUserSession,
    repository: PlantBoxRepository
) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.HourglassTop,
            contentDescription = null,
            tint = Color(0xFFD97706),
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Waiting for Admin Approval",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF111827)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Hello, ${session.fullName} (${session.email}).\n\nOnly the Super Admin can approve access (up to 5 active users). Ask the Admin to tap 'Approve' in the Admin Panel.",
            fontSize = 14.sp,
            color = Color(0xFF4B5563),
            textAlign = TextAlign.Center
        )

        if (statusNote != null) {
            Spacer(Modifier.height(10.dp))
            Text(statusNote ?: "", color = Color(0xFF1E3A8A), fontSize = 13.sp)
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                scope.launch {
                    checking = true
                    val res = repository.refreshAccessStatus().getOrNull()
                    checking = false
                    statusNote = when {
                        res == null -> "Access update checked."
                        res.isApproved -> "Approved!"
                        else -> "Still pending Admin approval."
                    }
                }
            },
            enabled = !checking,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3A8A)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (checking) "Checking..." else "Check Approval Status")
        }

        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                scope.launch { repository.signOut(wipeData = false) }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Sign Out")
        }
    }
}
