package abflow.repository

import abflow.domain.{CutoffKey, CutoffValues}
import zio.IO

trait CutoffRepository:
  def lookup(key: CutoffKey): IO[DatabaseFailure, CutoffValues]
