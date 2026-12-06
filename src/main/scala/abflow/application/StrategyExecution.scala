package abflow.application

import abflow.domain.*
import zio.Task
import zio.json.ast.Json

trait StrategySession:
  def execute(script: StrategyScript, maxRows: Int): Task[Vector[Json]]
  def updateOffers(decisions: Vector[OfferDecision]): Task[Unit]

trait StrategyExecution:
  def run[A](request: RequestData)(evaluate: StrategySession => Task[A]): Task[A]

trait Dco:
  def resolve(context: RequestContext, keys: Set[String]): Task[Json]

object Dco:
  val stub: Dco = new Dco:
    def resolve(context: RequestContext, keys: Set[String]): Task[Json] =
      zio.ZIO.succeed(Json.Obj())
