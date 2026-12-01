package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.data.LocalBillingStore
import com.example.firebase.configureAppCheck
import com.example.ui.KhataBillApp
import com.example.ui.theme.KhataBillTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase ops
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            KhataBillTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    val firebaseAuth = remember { runCatching { Firebase.auth }.getOrNull() }
    var currentUser by remember { mutableStateOf(firebaseAuth?.currentUser) }

    DisposableEffect(firebaseAuth) {
        if (firebaseAuth == null) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            firebaseAuth.addAuthStateListener(listener)
            onDispose { firebaseAuth.removeAuthStateListener(listener) }
        }
    }

    val user = currentUser
    val activeUserId = user?.uid ?: LocalBillingStore.OFFLINE_USER_ID
    val isCloudSignedIn = user != null

    // Seamless offline-first launch: works immediately offline without forcing login;
    // when signed in with Google, switches to Firebase Firestore Cloud Sync automatically.
    key(activeUserId) {
        KhataBillApp(
            currentUserId = activeUserId,
            isCloudSignedIn = isCloudSignedIn,
            userEmail = user?.email.orEmpty(),
            onAuthStateUpdated = { currentUser = firebaseAuth?.currentUser },
        )
    }
}
