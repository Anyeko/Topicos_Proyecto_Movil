package pe.gob.rsu.conductor.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.location.TrackingService
import pe.gob.rsu.conductor.ui.components.BottomNavBar
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.NavTab
import pe.gob.rsu.conductor.ui.history.HistoryScreen
import pe.gob.rsu.conductor.ui.history.TourDetailScreen
import pe.gob.rsu.conductor.ui.history.TourMapScreen
import pe.gob.rsu.conductor.ui.home.HomeScreen
import pe.gob.rsu.conductor.ui.login.LoginScreen
import pe.gob.rsu.conductor.ui.profile.ProfileScreen
import pe.gob.rsu.conductor.ui.programs.ProgramsScreen
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.ui.tour.FinishScreen
import pe.gob.rsu.conductor.ui.tour.TourScreen

object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
    const val PROGRAMS = "programs"
    const val HISTORY = "history"
    const val PROFILE = "profile"
    const val TOUR = "tour"
    const val FINISH = "finish"
    const val DETAIL = "tour/{id}"
    const val MAP = "tour/{id}/map"

    fun detail(id: Long) = "tour/$id"
    fun map(id: Long) = "tour/$id/map"
}

private val TABS = listOf(
    NavTab(Routes.HOME, "Hoy", Icons.Rounded.Home),
    NavTab(Routes.PROGRAMS, "Programaciones", Icons.Rounded.CalendarMonth),
    NavTab(Routes.HISTORY, "Historial", Icons.Rounded.History),
    NavTab(Routes.PROFILE, "Perfil", Icons.Rounded.Person),
)

private fun NavHostController.goTab(route: String) = navigate(route) {
    popUpTo(Routes.HOME) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as RsuApp).container
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    // Si el sistema rechaza el token, se vuelve al ingreso.
    LaunchedEffect(Unit) {
        container.sessionExpired.collect {
            container.session.clear()
            TrackingService.stop(context)
            container.tracking.end()
            nav.navigate(Routes.LOGIN) { popUpTo(0) }
            snackbar.showSnackbar("Su sesión terminó. Ingrese de nuevo.")
        }
    }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            containerColor = RsuColors.Bg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (TABS.any { it.route == route }) BottomNavBar(TABS, route) { nav.goTab(it) }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = if (container.session.isLoggedIn) Routes.HOME else Routes.LOGIN,
                modifier = Modifier.padding(padding),
            ) {
                composable(Routes.LOGIN) {
                    LoginScreen(onLoggedIn = { nav.navigate(Routes.HOME) { popUpTo(Routes.LOGIN) { inclusive = true } } })
                }
                composable(Routes.HOME) {
                    HomeScreen(
                        onOpenTour = { nav.navigate(Routes.TOUR) { launchSingleTop = true } },
                        onOpenTourDetail = { nav.navigate(Routes.detail(it)) },
                        onGoPrograms = { nav.goTab(Routes.PROGRAMS) },
                    )
                }
                composable(Routes.PROGRAMS) { ProgramsScreen(onGoToday = { nav.goTab(Routes.HOME) }) }
                composable(Routes.HISTORY) { HistoryScreen(onOpenTour = { nav.navigate(Routes.detail(it)) }) }
                composable(Routes.PROFILE) {
                    ProfileScreen(onLoggedOut = { nav.navigate(Routes.LOGIN) { popUpTo(0) } })
                }
                composable(Routes.TOUR) {
                    TourScreen(onStop = { nav.navigate(Routes.FINISH) }, onGone = { nav.popBackStack() })
                }
                composable(Routes.FINISH) {
                    FinishScreen(
                        onBack = { nav.popBackStack() },
                        onDone = {
                            nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } }
                            scope.launch { snackbar.showSnackbar("Recorrido finalizado correctamente") }
                        },
                    )
                }
                composable(Routes.DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    val id = e.arguments?.getLong("id") ?: 0L
                    TourDetailScreen(id, onBack = { nav.popBackStack() }, onOpenMap = { nav.navigate(Routes.map(id)) })
                }
                composable(Routes.MAP, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    TourMapScreen(e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                }
            }
        }
    }
}
