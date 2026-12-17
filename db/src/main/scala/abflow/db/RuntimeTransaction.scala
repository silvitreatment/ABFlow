package abflow.db

import doobie.Transactor
import zio.Task

trait RuntimeTransaction:
  def run[A](use: Transactor[Task] => Task[A]): Task[A]
