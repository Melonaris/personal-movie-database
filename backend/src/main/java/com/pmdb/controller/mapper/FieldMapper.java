package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.field.FieldResponse;
import com.pmdb.model.field.FieldMetadata;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Field metadata → {@code GET /api/fields} DTOs. */
@Mapper
public interface FieldMapper {

	List<FieldResponse> toResponses(List<FieldMetadata> fields);

	@Mapping(target = "options", source = "enumValues")
	@Mapping(target = "readOnly", expression = "java(field.readOnly())")
	@Mapping(target = "supportsUnknown", expression = "java(field.supportsUnknown())")
	@Mapping(target = "operators", expression = "java(field.operators())")
	@Mapping(target = "sortable", expression = "java(field.sortable())")
	@Mapping(target = "widget", expression = "java(field.widget())")
	@Mapping(target = "unknownDisplay", expression = "java(field.unknownDisplay())")
	FieldResponse toResponse(FieldMetadata field);

	default FieldResponse.Option toOption(String value) {
		return new FieldResponse.Option(value, humanize(value));
	}

	/** WANT_TO_WATCH → "Want to watch". Private, so MapStruct never uses it as a String conversion. */
	private static String humanize(String constant) {
		String words = Arrays.stream(constant.split("_"))
			.map(w -> w.toLowerCase(Locale.ROOT))
			.collect(Collectors.joining(" "));
		return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

}
