package abflow.repository

import abflow.domain.{CutoffDefaults, PointCutoffKey, PointCutoffRules}
import zio.IO

trait CutoffRepository:
  def rulesForPoint(key: PointCutoffKey): IO[DatabaseFailure, PointCutoffRules]
  def defaults: IO[DatabaseFailure, CutoffDefaults]
