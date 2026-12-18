package net.lumalyte.lg.di.runtime

/** Keep legacy error isolation while retaining ownership of already-created resources. */
internal fun startOptionalSecondVault(
    shutdown: RuntimeShutdown,
    start: () -> Unit,
    stop: () -> Unit,
    report: (Exception) -> Unit,
) {
    shutdown.register(ShutdownStage.FLUSH, "second guild vault", stop)
    try {
        start()
    } catch (failure: Exception) {
        report(failure)
    }
}
