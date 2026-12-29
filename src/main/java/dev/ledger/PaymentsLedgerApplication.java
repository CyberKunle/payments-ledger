package dev.ledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class PaymentsLedgerApplication {

	public static void main(String[] args) {
		SpringApplication.run(PaymentsLedgerApplication.class, args);
	}

}
