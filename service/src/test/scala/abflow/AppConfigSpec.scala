package abflow

import abflow.config.AppConfig
import com.typesafe.config.{ConfigFactory, ConfigResolveOptions}
import zio.*
import zio.config.typesafe.TypesafeConfigProvider
import zio.test.*

import scala.jdk.CollectionConverters.*

object AppConfigSpec extends ZIOSpecDefault:
  private val database = Map(
    "abflow.database.jdbc-url" -> "jdbc:postgresql://localhost:5432/abflow",
    "abflow.database.registry.password" -> "test-registry",
    "abflow.database.runtime.password" -> "test-runtime"
  )

  private def load(overrides: (String, String)*): IO[Config.Error, AppConfig] =
    val config = ConfigFactory.parseMap((database ++ overrides).asJava)
      .withFallback(ConfigFactory.parseResources("reference.conf"))
      .resolve(ConfigResolveOptions.noSystem())
    TypesafeConfigProvider.fromTypesafeConfig(config).load(AppConfig.descriptor)

  def spec = suite("ABFlow configuration")(
    test("loads bundled defaults and typed overrides") {
      for
        config <- load(
          "abflow.decision.max-offers" -> "42",
          "abflow.shadow.workers" -> "3",
          "abflow.database.registry.pool-size" -> "4"
        )
      yield assertTrue(
        config.decision.maxOffers == 42,
        config.shadow.workers == 3,
        config.database.registry.poolSize == 4,
        config.registry.refreshInterval == 2.minutes,
        config.dco.testPercent == 0,
        !config.toString.contains("test-registry"),
        !config.toString.contains("test-runtime")
      )
    },
    test("rejects a snapshot lifetime shorter than the refresh interval") {
      load("abflow.registry.refresh-seconds" -> "301").exit.map(result => assertTrue(result.isFailure))
    },
    test("rejects a statement timeout at the socket timeout") {
      load("abflow.database.socket-timeout-seconds" -> "2").exit.map(result => assertTrue(result.isFailure))
    },
    test("requires a DCO experiment key for an enabled assignment and caps the percentage") {
      for
        missingKey <- load("abflow.dco.mock-test-percent" -> "50").exit
        invalidPercent <- load("abflow.dco.mock-key" -> "experiment", "abflow.dco.mock-test-percent" -> "101").exit
      yield assertTrue(missingKey.isFailure, invalidPercent.isFailure)
    }
  )
