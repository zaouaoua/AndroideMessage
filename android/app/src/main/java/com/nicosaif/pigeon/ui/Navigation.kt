package com.nicosaif.pigeon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nicosaif.pigeon.data.SessionStore
import com.nicosaif.pigeon.ui.camera.CameraScreen
import com.nicosaif.pigeon.ui.chat.ChatScreen
import com.nicosaif.pigeon.ui.conversations.ConversationsScreen
import com.nicosaif.pigeon.ui.login.LoginScreen
import com.nicosaif.pigeon.ui.search.SearchScreen
import kotlinx.serialization.Serializable

@Serializable
data object LoginRoute

@Serializable
data object ConversationsRoute

@Serializable
data object SearchRoute

@Serializable
data class ChatRoute(val conversationId: Long)

@Serializable
data class CameraRoute(val conversationId: Long)

/**
 * Graphe de navigation. La session pilote l'accès : connexion → conversations, et toute
 * déconnexion (menu ou 401) ramène à l'écran de connexion en vidant la pile.
 */
@Composable
fun PigeonNavHost(sessionStore: SessionStore) {
    val session by sessionStore.state.collectAsStateWithLifecycle()
    val current = session
    if (current == null) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val navController = rememberNavController()
    val startDestination: Any = remember { if (current.isLoggedIn) ConversationsRoute else LoginRoute }
    val loggedIn = current.isLoggedIn

    LaunchedEffect(loggedIn) {
        val onLogin = navController.currentDestination?.hasRoute<LoginRoute>() == true
        if (loggedIn && onLogin) {
            navController.navigate(ConversationsRoute) {
                popUpTo<LoginRoute> { inclusive = true }
            }
        } else if (!loggedIn && !onLogin) {
            navController.navigate(LoginRoute) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        composable<LoginRoute> {
            LoginScreen()
        }
        composable<ConversationsRoute> {
            ConversationsScreen(
                onOpenConversation = { navController.navigate(ChatRoute(it)) },
                onSearch = { navController.navigate(SearchRoute) },
            )
        }
        composable<SearchRoute> {
            SearchScreen(
                onBack = { navController.popBackStack() },
                onOpenConversation = { id ->
                    navController.navigate(ChatRoute(id)) {
                        popUpTo<SearchRoute> { inclusive = true }
                    }
                },
            )
        }
        composable<ChatRoute> {
            ChatScreen(
                onBack = { navController.popBackStack() },
                onOpenCamera = { navController.navigate(CameraRoute(it)) },
            )
        }
        composable<CameraRoute> {
            CameraScreen(onClose = { navController.popBackStack() })
        }
    }
}
