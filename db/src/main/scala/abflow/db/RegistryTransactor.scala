package abflow.db

import abflow.config.DatabaseConfig
import com.zaxxer.hikari.{HikariConfig, HikariDataSource}
import doobie.Transactor
import zio.*
import zio.interop.catz.*

import java.util.concurrent.Executors
import scala.concurrent.ExecutionContext

object RegistryTransactor:
  val layer: ZLayer[DatabaseConfig, Throwable, Transactor[Task]] =
    ZLayer.scoped {
      for
        config <- ZIO.service[DatabaseConfig]
        connections <- ZIO.acquireRelease(ZIO.attempt(Executors.newFixedThreadPool(config.registry.poolSize))) {
          pool => ZIO.succeed(pool.shutdown())
        }
        dataSource <- ZIO.acquireRelease(ZIO.attemptBlocking {
          val hikari = new HikariConfig()
          val registry = config.registry
          hikari.setJdbcUrl(config.jdbcUrl)
          hikari.setUsername(registry.credentials.user)
          hikari.setPassword(registry.credentials.password.value.mkString)
          hikari.setMaximumPoolSize(registry.poolSize)
          hikari.setMinimumIdle(0)
          hikari.setInitializationFailTimeout(-1)
          hikari.setConnectionTimeout(registry.acquisitionTimeoutMs.toLong)
          hikari.addDataSourceProperty("connectTimeout", config.connectTimeoutSeconds.toString)
          hikari.addDataSourceProperty("socketTimeout", config.socketTimeoutSeconds.toString)
          new HikariDataSource(hikari)
        })(pool => ZIO.attemptBlocking(pool.close()).orDie)
      yield Transactor.fromDataSource[Task](dataSource, ExecutionContext.fromExecutor(connections))
    }
