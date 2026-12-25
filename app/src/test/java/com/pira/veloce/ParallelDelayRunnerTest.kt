package com.pira.veloce

import org.junit.Test

class ParallelDelayRunnerTest {
    @Test fun fortySevenServersCompleteIndependently() =
        ParallelDelayRunnerCheck.completionOrderAndLimit()

    @Test fun stopClosesActiveSocketAndAllowsRestart() =
        ParallelDelayRunnerCheck.cancellationClosesSocket()

    @Test fun eachServerUsesADifferentLoopbackSource() =
        ParallelDelayRunnerCheck.loopbackRoutesAreDistinct()
}
