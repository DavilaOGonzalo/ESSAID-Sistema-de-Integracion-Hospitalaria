package com.tecsup.essaid;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de entrada de la API REST de EssAid (modulo USER-WEB).
 *
 * @SpringBootApplication activa el escaneo de componentes: Spring crea los objetos
 * (@Service, @Repository, @RestController...) y los inyecta donde se necesiten.
 * Eso es Inversion de Control (IoC) + Inyeccion de Dependencias (DI).
 */
@SpringBootApplication
public class EssAidApplication {

    public static void main(String[] args) {
        SpringApplication.run(EssAidApplication.class, args);
    }
}
