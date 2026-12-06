package abflow.adapters.http

import sttp.tapir.Schema
import zio.json.JsonCodec

final case class ApiError(code: String, message: String) derives JsonCodec, Schema
