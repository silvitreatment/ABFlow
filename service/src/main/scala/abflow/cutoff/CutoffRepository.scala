package abflow.cutoff

import abflow.db.DatabaseFailure
import zio.IO

trait CutoffRepository:
  def rulesForPoint(key: PointCutoffKey): IO[DatabaseFailure, PointCutoffRules]
  def defaults: IO[DatabaseFailure, CutoffDefaults]
