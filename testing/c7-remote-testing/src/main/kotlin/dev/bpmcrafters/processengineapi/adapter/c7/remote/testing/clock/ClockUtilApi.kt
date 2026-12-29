package dev.bpmcrafters.processengineapi.adapter.c7.remote.testing.clock

import io.holunda.camunda.rest.clock.ClockTime
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestMethod

interface ClockUtilApi {

  companion object {
    const val CLOCK_OPERATION = "/clock"
  }

  @RequestMapping(
    method = [RequestMethod.GET],
    value = [CLOCK_OPERATION],
    produces = ["application/json"],
  )
  fun getCurrentTime(): ResponseEntity<ClockTime>

  @RequestMapping(
    method = [RequestMethod.PUT],
    value = [CLOCK_OPERATION],
    consumes = ["application/json"]
  )
  fun setCurrentTime(clockTime: ClockTime): ResponseEntity<Void>

}
