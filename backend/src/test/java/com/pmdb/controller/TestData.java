package com.pmdb.controller;

import org.springframework.jdbc.core.JdbcTemplate;

/** Cleanup for API tests (they can't roll back: each request runs its own transactions). */
public final class TestData {

	private TestData() {
	}

	public static void wipe(JdbcTemplate jdbc) {
		jdbc.update("delete from collection"); // step 28: links, memberships and reach rows cascade
		jdbc.update("delete from entry"); // and its roles (entry_cast cascades)
		jdbc.update("delete from person");
		jdbc.update("delete from composer");
		jdbc.update("delete from filmmaker"); // after the entries: their director and creator lists cascade
		jdbc.update("delete from tag");
		jdbc.update("delete from genre");
		jdbc.update("delete from studio"); // step 21, after the entries (their links cascade)
		jdbc.update("delete from network");
		jdbc.update("delete from saved_search");
		jdbc.update("delete from auth_session");
	}

}
