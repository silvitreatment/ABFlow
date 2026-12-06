package abflow.repository

final case class DatabaseFailure(operation: String, detail: String, retryable: Boolean)
    extends Exception(s"$operation: $detail")
