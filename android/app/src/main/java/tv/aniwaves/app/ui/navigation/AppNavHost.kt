package tv.aniwaves.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import tv.aniwaves.app.LocalAppContainer
import tv.aniwaves.app.data.Load
import tv.aniwaves.app.ui.components.Dest
import tv.aniwaves.app.ui.details.DetailsScreen
import tv.aniwaves.app.ui.home.HomeScreen
import tv.aniwaves.app.ui.latest.LatestScreen
import tv.aniwaves.app.ui.list.MyListScreen
import tv.aniwaves.app.ui.player.PlayerScreen
import tv.aniwaves.app.ui.search.SearchScreen
import tv.aniwaves.app.ui.settings.SettingsScreen
import tv.aniwaves.app.ui.top.TopScreen
import kotlin.random.Random

object Routes {
    const val DETAILS = "details/{animeId}"
    const val PLAYER = "player/{episodeId}?animeId={animeId}&audio={audio}"

    fun details(animeId: Int) = "details/$animeId"
    fun player(episodeId: String, animeId: Int, audio: String) =
        "player/${Uri.encode(episodeId)}?animeId=$animeId&audio=$audio"
}

@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    val openDetails: (Int) -> Unit = { nav.navigate(Routes.details(it)) }
    val play: (String, Int, String) -> Unit = { ep, anime, audio -> nav.navigate(Routes.player(ep, anime, audio)) }

    /** "⚄ Random": a surprise title from the popular list, straight to its page. */
    val random: () -> Unit = {
        scope.launch {
            val page = Random.nextInt(1, 6)
            val items = (container.load { search(sort = "popularity", page = page) } as? Load.Ok)?.value?.items.orEmpty()
            items.randomOrNull()?.let { nav.navigate(Routes.details(it.id)) }
        }
    }
    val goTo: (String) -> Unit = { dest -> if (dest == Dest.RANDOM) random() else nav.navigateTopLevel(dest) }

    // No cross-fade: the default 700 ms fade between screens is what makes D-pad navigation feel sluggish.
    NavHost(
        navController = nav,
        startDestination = Dest.HOME,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable(Dest.HOME) {
            HomeScreen(onNavigate = goTo, onOpen = openDetails, onPlay = { ep, anime -> play(ep, anime, "") })
        }
        composable(Dest.LATEST) { LatestScreen(onNavigate = goTo, onOpen = openDetails) }
        composable(Dest.TOP) { TopScreen(onNavigate = goTo, onOpen = openDetails) }
        composable(Dest.SEARCH) { SearchScreen(onNavigate = goTo, onOpen = openDetails, onRandom = random) }
        composable(Dest.LIST) { MyListScreen(onNavigate = goTo, onOpen = openDetails) }
        composable(Dest.SETTINGS) { SettingsScreen(onNavigate = goTo) }
        composable(
            Routes.DETAILS,
            arguments = listOf(navArgument("animeId") { type = NavType.IntType }),
        ) { entry ->
            DetailsScreen(
                animeId = entry.arguments?.getInt("animeId") ?: 0,
                onBack = { nav.popBackStack() },
                onPlay = play,
                onRandom = random,
                onOpenAnime = { other ->
                    // Swap seasons in place, so Back still leads out of the show, not through every season.
                    nav.navigate(Routes.details(other)) { popUpTo(Routes.DETAILS) { inclusive = true } }
                },
            )
        }
        composable(
            Routes.PLAYER,
            arguments = listOf(
                navArgument("episodeId") { type = NavType.StringType },
                navArgument("animeId") { type = NavType.IntType; defaultValue = 0 },
                navArgument("audio") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            val animeId = entry.arguments?.getInt("animeId") ?: 0
            PlayerScreen(
                animeId = animeId,
                episodeId = entry.arguments?.getString("episodeId").orEmpty(),
                audio = entry.arguments?.getString("audio").orEmpty(),
                onExit = { nav.popBackStack() },
                onPlayEpisode = { nextId, audio ->
                    // Replace the current player so Back goes to details, not the previous episode.
                    nav.navigate(Routes.player(nextId, animeId, audio)) {
                        popUpTo(Routes.PLAYER) { inclusive = true }
                    }
                },
            )
        }
    }
}

internal fun NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(Dest.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
