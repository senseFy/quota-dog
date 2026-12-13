package saien.quotadog

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.fail

/**
 * Live desktop smoke test against the local Factory droid CLI credentials.
 * Skips automatically when `droid` has not been signed in on this machine, or when its
 * sign-in is about to expire (renewing it belongs to the CLI, never to this test).
 */
class DroidLiveImportTest {
    @Test
    fun importsLocalCredentialsAndFetchesUsageWindows() = runBlocking {
        val cli = runCatching { loadDroidCredentialsFromCli() }.getOrElse { error ->
            if (error is ProviderException && error.state == AuthState.NotConfigured) {
                println("SKIP live Droid import: ${error.message}")
                return@runBlocking
            }
            throw error
        }
        if (cli.isExpired(bufferMillis = 10 * 60_000L)) {
            println("SKIP live Droid import: the droid CLI sign-in expires within 10 minutes. Run `droid` first.")
            return@runBlocking
        }

        // An in-memory store: never read, replace or log out an installed QuotaDog's accounts.
        val tokens = SettingsTokenStore(MapSettings())
        val client = QuotaDogClient(tokenStore = tokens)
        val workosOrg = DroidAuthParser.jwtStringClaim(cli.accessToken, "org_id")
        val failures = mutableListOf<String>()
        suspend fun check(label: String, key: AccountKey) {
            val snapshot = runCatching { client.refreshUsage(key) }.getOrElse { error ->
                failures += "$label: ${error::class.simpleName} ${(error as? ProviderException)?.state} ${error.message}"
                return
            }
            if (snapshot.windows.isEmpty()) failures += "$label: no quota windows"
            println(
                "Droid live OK [$label] account=${if (snapshot.accountEmail.isNullOrBlank()) "missing" else "present"} " +
                    "plan=${snapshot.planLabel} windows=${snapshot.windows.joinToString { "${it.id}:${it.usedRatio}" }}",
            )
        }

        check("droid CLI import", client.importDroidAccount())
        // The shape a Factory device-code sign-in stores: the bearer's WorkOS organization ID.
        // No refresh token, so nothing here can renew (and rotate) the CLI's session.
        if (workosOrg != null) {
            check("WorkOS organization ID", tokens.save(ProviderId.DROID, cli.copy(refreshToken = "", accountId = workosOrg)))
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }
}
