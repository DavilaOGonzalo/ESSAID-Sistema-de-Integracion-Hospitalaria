package org.essaid.h1;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
@Configuration @EnableScheduling class ReservationExpiry {
 private final HospitalService service;
 ReservationExpiry(HospitalService service){this.service=service;}
 @Scheduled(fixedDelay=60000,initialDelay=60000) public void expire(){service.expireHolds();}
}
