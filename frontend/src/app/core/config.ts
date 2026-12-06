/**
 * Indirizzo delle API di MiniBank.
 *
 * L'app gira su http://localhost:4200 e chiama http://localhost:8080: due "origini" diverse (porta diversa),
 * quindi il browser applica le regole CORS. È il backend a dover dire "accetto richieste da localhost:4200"
 * (vedi CorsConfig nel progetto Spring Boot).
 */
export const API_URL = 'http://localhost:8080/api/v1';
