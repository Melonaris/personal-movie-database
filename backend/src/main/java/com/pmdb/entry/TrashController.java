package com.pmdb.entry;

import com.pmdb.entry.EntryDtos.EntryView;
import com.pmdb.entry.EntryDtos.Page;
import com.pmdb.security.SessionContext;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The trash. Hidden filtering applies here too: in normal mode hidden entries in the trash are neither listed,
 * restored, deleted nor emptied.
 * <ul>
 * <li>{@code GET /api/trash?page=&size=}: deleted entries, most recently deleted first</li>
 * <li>{@code POST /api/trash/{id}/restore}</li>
 * <li>{@code DELETE /api/trash/{id}}: delete permanently (the UI asks for confirmation)</li>
 * <li>{@code DELETE /api/trash}: empty the trash</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/trash")
public class TrashController {

	private final EntryService service;

	public TrashController(EntryService service) {
		this.service = service;
	}

	@GetMapping
	public Page<EntryView> list(SessionContext ctx, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size) {
		return service.trash(ctx, page, size);
	}

	@PostMapping("/{id}/restore")
	public EntryView restore(SessionContext ctx, @PathVariable UUID id) {
		return service.restore(ctx, id);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deletePermanently(SessionContext ctx, @PathVariable UUID id) {
		service.deletePermanently(ctx, id);
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void empty(SessionContext ctx) {
		service.emptyTrash(ctx);
	}

}
