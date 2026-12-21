package io.github.surang.mentorloop.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.model.TodaySnapshot
import io.github.surang.mentorloop.domain.model.TodoItem
import io.github.surang.mentorloop.domain.model.todayTodos
import io.github.surang.mentorloop.ui.chat.ChatScreen
import io.github.surang.mentorloop.ui.components.EditorialBottomBar
import io.github.surang.mentorloop.ui.goals.GoalTodoController
import io.github.surang.mentorloop.ui.goals.GoalsScreen
import io.github.surang.mentorloop.ui.navigation.TopLevelDestination
import io.github.surang.mentorloop.ui.onboarding.OnboardingScreen
import io.github.surang.mentorloop.ui.settings.SettingsScreen
import io.github.surang.mentorloop.ui.theme.MentorLoopTheme
import io.github.surang.mentorloop.ui.theme.MentorTheme
import io.github.surang.mentorloop.ui.today.TodayScreen
import io.github.surang.mentorloop.ui.today.rememberTodayPlanController

private const val ONBOARDING_ROUTE = "onboarding"

/**
 * Root composable of the app. Tests render this directly with a test [AppContainer].
 *
 * The default start destination stays on Today. [startWithOnboarding] exists for tests and
 * future first-run wiring; the onboarding shell is also reachable from Settings at any time.
 */
@Composable
fun MentorLoopRoot(
    container: AppContainer,
    modifier: Modifier = Modifier,
    darkTheme: Boolean? = null,
    startWithOnboarding: Boolean = false,
    openChatMessageId: Long? = null,
    onOpenChatMessageConsumed: () -> Unit = {},
) {
    val useDarkTheme = darkTheme ?: isSystemInDarkTheme()
    MentorLoopTheme(darkTheme = useDarkTheme) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val startDestination = remember(startWithOnboarding) {
            if (startWithOnboarding) ONBOARDING_ROUTE else TopLevelDestination.Today.route
        }
        val currentRoute = backStackEntry?.destination?.route ?: startDestination
        val isOnboarding = currentRoute == ONBOARDING_ROUTE
        val currentDestination = TopLevelDestination.entries.firstOrNull { it.route == currentRoute }
            ?: TopLevelDestination.Today
        var chatTargetMessageId by remember { mutableStateOf<Long?>(null) }

        LaunchedEffect(openChatMessageId) {
            val target = openChatMessageId ?: return@LaunchedEffect
            chatTargetMessageId = target
            if (currentRoute != TopLevelDestination.Chat.route) {
                navController.navigate(TopLevelDestination.Chat.route) {
                    launchSingleTop = true
                }
            }
            onOpenChatMessageConsumed()
        }

        val navigateToMain = {
            navController.navigate(TopLevelDestination.Today.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = true
                }
                launchSingleTop = true
            }
        }

        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = MentorTheme.colors.paper,
            contentWindowInsets = WindowInsets.statusBars,
            bottomBar = {
                if (!isOnboarding) {
                    EditorialBottomBar(
                        current = currentDestination,
                        onSelect = { destination ->
                            if (destination != currentDestination) {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                enterTransition = { fadeIn(animationSpec = tween(220, delayMillis = 30)) },
                exitTransition = { fadeOut(animationSpec = tween(140)) },
                popEnterTransition = { fadeIn(animationSpec = tween(220, delayMillis = 30)) },
                popExitTransition = { fadeOut(animationSpec = tween(140)) },
            ) {
                composable(TopLevelDestination.Today.route) {
                    val scope = rememberCoroutineScope()
                    val controller = remember(container, scope) {
                        GoalTodoController(container, scope)
                    }
                    val planController = rememberTodayPlanController(container)
                    val goals by container.goalStore.goals.collectAsState(initial = emptyList())
                    val allTodos by container.todoStore.todos.collectAsState(initial = emptyList())
                    val now = container.clock.localDateTime()
                    val plan = planController.plan
                    val scopedTodos = remember(allTodos, now) {
                        todayTodos(allTodos, now, container.clock.zone)
                    }
                    val snapshot = remember(plan, scopedTodos, goals) {
                        val goalTitles = goals.associate { it.id to it.title }
                        TodaySnapshot(
                            plan = plan,
                            todos = scopedTodos.map { todo ->
                                TodoItem(
                                    id = todo.id,
                                    title = todo.title,
                                    goalTitle = todo.goalId?.let { goalTitles[it] },
                                    dueAt = todo.dueAt,
                                    estimatedMinutes = todo.estimatedMinutes,
                                    isCompleted = todo.isCompleted,
                                )
                            },
                        )
                    }
                    TodayScreen(
                        snapshot = snapshot,
                        now = now,
                        onOpenChat = {
                            navController.navigate(TopLevelDestination.Chat.route) {
                                launchSingleTop = true
                            }
                        },
                        goals = goals,
                        allTodos = allTodos,
                        onToggleTodo = controller::toggleTodo,
                        onCreateTodo = { draft -> controller.createTodo(draft) },
                        onUpdateTodo = { id, draft -> controller.updateTodo(id, draft) },
                        onDeleteTodo = controller::deleteTodo,
                        planLoading = planController.isLoading,
                        planError = planController.loadError,
                        planActionError = planController.actionError,
                        actionError = controller.operationError,
                        onDismissActionError = controller::clearOperationError,
                        onGeneratePlan = planController::retryTodayPlan,
                        onRegeneratePlan = planController::regenerateTodayPlan,
                        onSaveCheckinEdit = planController::updateCheckin,
                        supervisionPaused = planController.schedule.paused,
                    )
                }
                composable(TopLevelDestination.Chat.route) {
                    ChatScreen(
                        container = container,
                        targetMessageId = chatTargetMessageId,
                        onTargetMessageShown = { chatTargetMessageId = null },
                    )
                }
                composable(TopLevelDestination.Goals.route) {
                    GoalsScreen(container = container)
                }
                composable(TopLevelDestination.Settings.route) {
                    SettingsScreen(
                        container = container,
                        onOpenOnboarding = {
                            navController.navigate(ONBOARDING_ROUTE) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable(ONBOARDING_ROUTE) {
                    OnboardingScreen(
                        container = container,
                        onSkip = navigateToMain,
                        onFinish = navigateToMain,
                    )
                }
            }
        }
    }
}
