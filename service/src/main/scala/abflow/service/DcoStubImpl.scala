package abflow.service

import abflow.config.DcoConfig
import abflow.domain.RequestContext
import zio.*
import zio.json.ast.Json

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest

final class DcoStubImpl(config: DcoConfig) extends Dco:
  def resolve(context: RequestContext, keys: Set[String]): UIO[Json] =
    ZIO.succeed {
      context.ssoId.filter(_.nonEmpty) match
        case Some(ssoId) if config.testPercent > 0 && keys.contains(config.mockKey) =>
          val input = s"${config.mockKey}\u0000$ssoId".getBytes(UTF_8)
          val digest = MessageDigest.getInstance("SHA-256").digest(input)
          val bucket = Integer.remainderUnsigned(ByteBuffer.wrap(digest).getInt(), 100)
          val group = if bucket < config.testPercent then "test" else "control"
          Json.Obj(config.mockKey -> Json.Str(group))
        case _ => Json.Obj()
    }

object DcoStubImpl:
  val layer: URLayer[DcoConfig, Dco] = ZLayer.fromFunction(new DcoStubImpl(_))
