package abflow.http.admin

import abflow.demo.{DemoExchange, DemoTrafficRepository}
import abflow.http.ApiError
import sttp.model.StatusCode
import sttp.tapir.json.zio.*
import sttp.tapir.server.ziohttp.ZioHttpInterpreter
import sttp.tapir.ztapir.*
import zio.*

final class DemoTrafficEndpoint private (repository: DemoTrafficRepository):
  private val recent = endpoint.get
    .in("admin" / "demo" / "traffic")
    .out(header("Cache-Control", "no-store"))
    .out(jsonBody[Vector[DemoExchange]])
    .errorOut(statusCode.and(jsonBody[ApiError]))
    .zServerLogic[Any] { _ =>
      repository.recent.mapError { _ =>
        StatusCode.ServiceUnavailable -> ApiError("DEMO_TRAFFIC_UNAVAILABLE", "Журнал демо-трафика недоступен.")
      }
    }

  val routes = ZioHttpInterpreter().toHttp[Any](recent)

object DemoTrafficEndpoint:
  val layer: URLayer[DemoTrafficRepository, DemoTrafficEndpoint] =
    ZLayer.fromFunction((repository: DemoTrafficRepository) => new DemoTrafficEndpoint(repository))
