package com.pmdb;

import com.pmdb.auth.HashPasswordCommand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@org.springframework.boot.context.properties.ConfigurationPropertiesScan
public class BackendApplication {

	public static void main(String[] args) {
		if (args.length > 0 && HashPasswordCommand.NAME.equals(args[0])) {
			System.exit(HashPasswordCommand.run(System.console(), System.in, System.out, System.err));
			return;
		}
		SpringApplication.run(BackendApplication.class, args);
	}

}
