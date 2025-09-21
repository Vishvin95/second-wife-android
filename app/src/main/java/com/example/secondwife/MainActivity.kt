package com.example.secondwife

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.secondwife.ui.theme.SecondWifeTheme
import com.example.secondwife.ui.screens.AuthScreen
import com.example.secondwife.ui.screens.LoginScreen
import com.example.secondwife.ui.screens.HomeScreen
import com.example.secondwife.ui.screens.GroupsScreen
import com.example.secondwife.ui.screens.GroupDetailScreen
import com.example.secondwife.ui.screens.CreateGroupScreen
import com.example.secondwife.ui.screens.GroupListScreen
import com.example.secondwife.ui.screens.AddExpenseScreen
import com.example.secondwife.ui.screens.InsightsScreen
import com.example.secondwife.ui.screens.ManualExpenseScreen
import com.example.secondwife.ui.screens.InvoiceUploadScreen
import com.example.secondwife.ui.screens.CameraReceiptScreen
import com.example.secondwife.ui.screens.VoiceExpenseScreen
import com.example.secondwife.ui.screens.CompanionScreen
import com.example.secondwife.ui.screens.AddMemberToGroupScreen
import com.example.secondwife.di.ServiceLocator

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SecondWifeTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val navController = rememberNavController()
                    AppNavHost(navController = navController)
                }
            }
        }
    }
}

object Routes {
    const val AUTH = "auth"
    const val LOGIN = "login"
    const val HOME = "home"
    const val GROUPS_LIST = "groups_list"
    const val GROUP_DETAIL = "group_detail/{groupId}"
    const val CREATE_GROUP = "create_group"
    const val GROUPS = "groups"
    const val ADD_EXPENSE = "add_expense"
    const val INSIGHTS = "insights"
    const val MANUAL = "manual/{groupId}"
    const val VOICE_EXPENSE = "voice_expense/{groupId}"
    const val INVOICE_UPLOAD = "invoice_upload/{groupId}"
    const val CAMERA_RECEIPT = "camera_receipt/{groupId}"
    const val ADD_MEMBER = "add_member/{groupId}/{groupName}"
    const val COMPANION = "companion" // AI Companion for free context
}

@Composable
fun AppNavHost(navController: NavHostController) {
    NavHost(
        navController = navController, 
        startDestination = Routes.LOGIN,
        enterTransition = {
            slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
            ) + fadeIn(animationSpec = tween(300))
        },
        exitTransition = {
            slideOutHorizontally(
                targetOffsetX = { -it },
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
            ) + fadeOut(animationSpec = tween(300))
        },
        popEnterTransition = {
            slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
            ) + fadeIn(animationSpec = tween(300))
        },
        popExitTransition = {
            slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
            ) + fadeOut(animationSpec = tween(300))
        }
    ) {
        composable(Routes.LOGIN) {
            LoginScreen(onSubmit = { userId -> navController.navigate(Routes.HOME) { popUpTo(Routes.LOGIN) { inclusive = true } } })
        }
        composable(Routes.HOME) {
            HomeScreen(
                userId = "user@example.com",
                onViewGroups = { navController.navigate(Routes.GROUPS_LIST) },
                onCreateGroup = { navController.navigate(Routes.CREATE_GROUP) },
                onOpenCompanion = { navController.navigate(Routes.COMPANION) }
            )
        }
        composable(Routes.GROUPS_LIST) {
            GroupsScreen(onGroupClick = { id -> navController.navigate("group_detail/$id") }, onCreateGroup = { navController.navigate(Routes.CREATE_GROUP) })
        }
        composable(Routes.CREATE_GROUP) {
            CreateGroupScreen(onCreated = { navController.navigate(Routes.GROUPS_LIST) { popUpTo(Routes.GROUPS_LIST) { inclusive = true } } }, ownerUserId = 1) // TODO: Get from auth service
        }
        composable(Routes.GROUP_DETAIL) { backStackEntry ->
            val gid = backStackEntry.arguments?.getString("groupId")?.toIntOrNull() ?: 0
            
            // Get the actual group name from repository
            val groups by ServiceLocator.groupRepository.groups.collectAsState()
            val groupName = groups.find { it.id == gid }?.name ?: "Group $gid"
            
            GroupDetailScreen(
                groupId = gid,
                groupName = groupName,
                onManual = { navController.navigate("manual/$gid") },
                onInvoiceUpload = { navController.navigate("invoice_upload/$gid") },
                onCameraCapture = { navController.navigate("camera_receipt/$gid") },
                onVoiceExpense = { navController.navigate("voice_expense/$gid") },
                onAddMember = { 
                    val encodedGroupName = java.net.URLEncoder.encode(groupName, "UTF-8")
                    navController.navigate("add_member/$gid/$encodedGroupName") 
                }
            )
        }
        composable(Routes.GROUPS) {
            GroupListScreen(
                onAddExpense = { navController.navigate(Routes.ADD_EXPENSE) },
                onOpenInsights = { navController.navigate(Routes.INSIGHTS) }
            )
        }
        composable(Routes.ADD_EXPENSE) {
            AddExpenseScreen(
                onBack = { navController.popBackStack() },
                onOpenManual = { navController.navigate("manual/1") } // TODO: Pass actual groupId
            )
        }
        composable(Routes.INSIGHTS) {
            InsightsScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.MANUAL) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId")?.toIntOrNull() ?: 1
            ManualExpenseScreen(
                onSave = { response ->
                    // Show success message and navigate back
                    // TODO: Show success toast with response.message
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() },
                groupId = groupId,
                purchaserUserId = 1 // TODO: Get from auth service
            )
        }
        composable(Routes.INVOICE_UPLOAD) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId")?.toIntOrNull() ?: 0
            InvoiceUploadScreen(
                groupId = groupId,
                purchaserUserId = 1, // In production, get from auth state
                onExpenseCreated = { expense ->
                    // Navigate back to group detail screen after expense is created
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.CAMERA_RECEIPT) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId")?.toIntOrNull() ?: 0
            CameraReceiptScreen(
                groupId = groupId,
                purchaserUserId = 1, // In production, get from auth state
                onExpenseCreated = { expense ->
                    // Navigate back to group detail screen after expense is created
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.VOICE_EXPENSE) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId")?.toIntOrNull() ?: 0
            VoiceExpenseScreen(
                groupId = groupId,
                purchaserUserId = 1, // In production, get from auth state
                onExpenseCreated = { expense ->
                    // Navigate back to group detail screen after expense is created
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.ADD_MEMBER) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: ""
            val encodedGroupName = backStackEntry.arguments?.getString("groupName") ?: ""
            val groupName = try {
                java.net.URLDecoder.decode(encodedGroupName, "UTF-8")
            } catch (e: Exception) {
                encodedGroupName
            }
            AddMemberToGroupScreen(
                groupId = groupId,
                groupName = groupName,
                onMemberAdded = {
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.COMPANION) {
            CompanionScreen(
                onBack = { navController.popBackStack() },
                speechService = ServiceLocator.speechRecognitionService
            )
        }
    }
}