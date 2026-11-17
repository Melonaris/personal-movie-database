package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.label.FullLabelResponse;
import com.pmdb.controller.dto.label.LabelResponse;
import com.pmdb.controller.dto.label.LabelUpdateRequest;
import com.pmdb.controller.dto.label.LabelView;
import com.pmdb.model.entity.Label;
import com.pmdb.security.SessionContext;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * Tags and genres → response DTOs. The response type is chosen by mode: {@link FullLabelResponse} (with
 * {@code hidden}) for full sessions, {@link LabelResponse} (no such property) for normal ones.
 */
@Mapper
public interface LabelMapper {

	default LabelView toView(SessionContext ctx, Label label) {
		return ctx.fullAccess() ? toFull(label) : toNormal(label);
	}

	default List<LabelView> toViews(SessionContext ctx, List<? extends Label> labels) {
		return labels.stream().map(l -> toView(ctx, l)).toList();
	}

	LabelResponse toNormal(Label label);

	FullLabelResponse toFull(Label label);

	/**
	 * The {@code hidden} value of an update, for the service: only a full session's value is read at all; a normal
	 * session's is dropped whatever it is, like any unknown property.
	 */
	default Boolean hiddenOf(SessionContext ctx, LabelUpdateRequest request) {
		return ctx.fullAccess() && request != null ? HiddenFlag.parse(request.hidden()) : null;
	}

}
