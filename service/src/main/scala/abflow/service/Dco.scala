package abflow.service

import abflow.domain.RequestContext
import zio.Task
import zio.json.ast.Json

trait Dco:
  def resolve(context: RequestContext, keys: Set[String]): Task[Json]
