package dev.bpmcrafters.processengineapi.adapter.c7.remote.testing

import dev.bpmcrafters.processengineapi.adapter.c7.remote.testing.clock.ClockUtilApiClient
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestCapabilities
import io.holunda.camunda.rest.clock.ClockTime
import org.springframework.beans.factory.getBean
import org.springframework.context.ConfigurableApplicationContext
import java.time.Duration

internal class C7RemoteProcessTestCapabilities(application: ConfigurableApplicationContext) : ProcessTestCapabilities {

  private val clockUtil = application.getBean<ClockUtilApiClient>()

  override fun supportsTimeTravel() = true
  override fun timePasses(duration: Duration) {
    val currentTime = clockUtil.getCurrentTime().body!!
    val newTime = ClockTime(currentTime.currentTime.plus(duration))
    clockUtil.setCurrentTime(newTime)
  }
}
