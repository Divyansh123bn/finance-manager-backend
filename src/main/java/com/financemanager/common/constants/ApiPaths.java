package com.financemanager.common.constants;

public final class ApiPaths {

	public static final String API_BASE = "/api";
	public static final String HEALTH = API_BASE + "/health";
	public static final String AUTH = API_BASE + "/auth";
	public static final String AUTH_REGISTER = AUTH + "/register";
	public static final String AUTH_LOGIN = AUTH + "/login";
	public static final String ACCOUNTS = API_BASE + "/accounts";
	public static final String TRANSACTIONS = API_BASE + "/transactions";
	public static final String BUDGETS = API_BASE + "/budgets";
	public static final String RECURRING = API_BASE + "/recurring";
	public static final String BILLS = API_BASE + "/bills";
	public static final String GOALS = API_BASE + "/goals";
	public static final String CATEGORIES = API_BASE + "/categories";
	public static final String TRANSFERS = API_BASE + "/transfers";
	public static final String SETTINGS = API_BASE + "/settings";
	public static final String DATA = API_BASE + "/data";

	private ApiPaths() {
	}
}
