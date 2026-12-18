package abflow.dco

import abflow.decision.request.RequestContext
import zio.*
import zio.json.ast.Json

final class DcoStubImpl(config: DcoConfig) extends Dco:
  def resolve(context: RequestContext, keys: Set[String]): UIO[Json] =
    ZIO.succeed {
      context.ssoId.filter(_.nonEmpty) match
        case Some(ssoId) if config.testPercent > 0 && keys.contains(config.mockKey) =>
          val bucket = Math.floorMod(ssoId.hashCode, 100)
          val group = if bucket < config.testPercent then "test" else "control"
          Json.Obj(config.mockKey -> Json.Str(group))
        case _ => Json.Obj()
    }

object DcoStubImpl:
  val layer: URLayer[DcoConfig, Dco] = ZLayer.fromFunction(new DcoStubImpl(_))
