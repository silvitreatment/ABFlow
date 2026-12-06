package abflow.service

import abflow.domain.RequestContext
import zio.*
import zio.json.ast.Json

final class DcoStubImpl extends Dco:
  def resolve(context: RequestContext, keys: Set[String]): UIO[Json] =
    ZIO.succeed(Json.Obj())

object DcoStubImpl:
  val layer: ULayer[Dco] = ZLayer.succeed(new DcoStubImpl)
