package abflow.db

import doobie.Transactor
import zio.Task

trait RuntimeTransaction:
  /** Runs all operations on one connection and rolls back on exit. */
  def run[A](use: Transactor[Task] => Task[A]): Task[A]
