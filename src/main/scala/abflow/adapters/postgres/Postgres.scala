package abflow.adapters.postgres

import com.zaxxer.hikari.{HikariConfig, HikariDataSource}
import doobie.Transactor
import zio.{Scope, Task, ZIO}
import zio.interop.catz.*

import java.util.concurrent.Executors
import scala.concurrent.ExecutionContext

object Postgres:
  final case class Credentials(user: String, password: String)

  def pooled(url: String, credentials: Credentials, poolSize: Int): ZIO[Scope, Throwable, Transactor[Task]] =
    for
      connections <- ZIO.acquireRelease(ZIO.attempt(Executors.newFixedThreadPool(poolSize))) { pool =>
        ZIO.succeed(pool.shutdown())
      }
      dataSource <- ZIO.acquireRelease(ZIO.attemptBlocking {
        val config = new HikariConfig()
        config.setJdbcUrl(url)
        config.setUsername(credentials.user)
        config.setPassword(credentials.password)
        config.setMaximumPoolSize(poolSize)
        config.setMinimumIdle(0)
        config.setInitializationFailTimeout(-1)
        config.setConnectionTimeout(3000)
        config.addDataSourceProperty("connectTimeout", "3")
        config.addDataSourceProperty("socketTimeout", "15")
        new HikariDataSource(config)
      })(pool => ZIO.attemptBlocking(pool.close()).orDie)
    yield Transactor.fromDataSource[Task](dataSource, ExecutionContext.fromExecutor(connections))
