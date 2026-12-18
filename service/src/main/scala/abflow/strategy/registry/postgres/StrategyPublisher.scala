package abflow.strategy.registry.postgres

import abflow.db.DatabaseConfig
import abflow.strategy.registry.StrategyPublication
import cats.syntax.all.*
import doobie.*
import doobie.implicits.*
import zio.*
import zio.interop.catz.*

import java.util.Properties
import zio.json.*

final class StrategyPublisher(config: DatabaseConfig, password: String):
  private val properties = new Properties()
  properties.setProperty("user", "abflow_publisher")
  properties.setProperty("password", password)
  properties.setProperty("connectTimeout", config.connectTimeoutSeconds.toString)
  properties.setProperty("socketTimeout", config.socketTimeoutSeconds.toString)
  properties.setProperty("options", "-c statement_timeout=5000")

  private val database = Transactor.fromDriverManager[Task]("org.postgresql.Driver", config.jdbcUrl, properties, None)

  def save(publication: StrategyPublication): Task[Option[Int]] =
    val bundle = publication.bundle
    val id = bundle.id
    val editorData = publication.editorData

    // Match the checksum of the CLI bundle. The editor data is stored separately.
    def checksum(version: Int): Fragment =
      val json = bundle.copy(version = version).toJson
      fr"sha256(convert_to($json::jsonb::text, 'UTF8'))"

    // Compare a previous save using the version assigned by PostgreSQL.
    val template = bundle.toJson
    val existing = sql"""
      SELECT version FROM registry.sql_strategy_versions
      WHERE strategy_id = $id AND version >= ${bundle.version}
        AND editor_data = $editorData::jsonb
        AND checksum = sha256(convert_to(($template::jsonb || jsonb_build_object('version', version))::text, 'UTF8'))
      ORDER BY version DESC LIMIT 1
    """.query[Int].option

    val latest = sql"""
      SELECT version FROM registry.sql_strategy_versions WHERE strategy_id = $id ORDER BY version DESC LIMIT 1
    """.query[Int].option

    def insert(version: Int): ConnectionIO[Option[Int]] =
      for
        count <- (fr"""
          INSERT INTO registry.sql_strategy_versions
            (strategy_id, version, name, description, checksum, editor_data)
          VALUES ($id, $version, ${bundle.name}, ${bundle.description},
        """ ++ checksum(version) ++ fr""", $editorData::jsonb)
          ON CONFLICT (strategy_id, version) DO NOTHING
        """).update.run
        _ <- bundle.scripts.traverse_ { script =>
          sql"""
            INSERT INTO registry.sql_strategy_scripts
              (strategy_id, version, script_type, script_file, script_sql, execution_order)
            VALUES ($id, $version, ${script.scriptType}::registry.script_type,
              ${script.scriptFile}, ${script.scriptSql}, ${script.executionOrder})
          """.update.run
        }.whenA(count == 1)
      yield Option.when(count == 1)(version)

    (for
      _ <- sql"INSERT INTO registry.sql_strategies (id) VALUES ($id) ON CONFLICT DO NOTHING".update.run
      saved <- existing.flatMap {
        case Some(version) => (Some(version): Option[Int]).pure[ConnectionIO]
        case None => latest.flatMap {
          case Some(Int.MaxValue) => Option.empty[Int].pure[ConnectionIO]
          case previous => insert(math.max(bundle.version, previous.fold(1)(_ + 1)))
        }
      }
    yield saved).transact(database)
