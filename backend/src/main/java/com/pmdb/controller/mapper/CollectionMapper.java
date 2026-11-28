package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.collection.CollectionCreateRequest;
import com.pmdb.controller.dto.collection.CollectionDetailResponse;
import com.pmdb.controller.dto.collection.CollectionDetailResponse.CollectionParentResponse;
import com.pmdb.controller.dto.collection.CollectionResponse;
import com.pmdb.controller.dto.collection.CoverEntryResponse;
import com.pmdb.controller.dto.collection.CollectionUpdateRequest;
import com.pmdb.controller.dto.collection.CollectionView;
import com.pmdb.controller.dto.collection.FullCollectionResponse;
import com.pmdb.model.CollectionDetail;
import com.pmdb.model.CollectionEdit;
import com.pmdb.model.CollectionInfo;
import com.pmdb.model.NewCollection;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.EntryCollection;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * Collections (step 28) → response DTOs, and the requests → service inputs. The response type is chosen by mode:
 * {@link FullCollectionResponse} (with {@code hidden}) for full sessions, {@link CollectionResponse} (no such property)
 * for normal ones. The create's {@code hidden} is read only for a full session ({@link HiddenFlag#parse}); a normal
 * session's value is dropped whatever it is. The edit has no {@code hidden} (the flag never changes).
 */
@Mapper
public interface CollectionMapper {

	default CollectionView toView(SessionContext ctx, CollectionInfo info) {
		EntryCollection c = info.collection();
		if (ctx.fullAccess()) {
			return new FullCollectionResponse(c.getId(), c.getName(), c.getDescription(), info.parentIds(),
					info.topLevel(), info.memberCount(), info.childCount(), info.entryCount(), cover(info),
					c.isHidden());
		}
		return new CollectionResponse(c.getId(), c.getName(), c.getDescription(), info.parentIds(), info.topLevel(),
				info.memberCount(), info.childCount(), info.entryCount(), cover(info));
	}

	/** The cover's tiles (step 28.17). */
	private static List<CoverEntryResponse> cover(CollectionInfo info) {
		return info.cover().stream().map(e -> new CoverEntryResponse(e.title(), e.posterPath())).toList();
	}

	default List<CollectionView> toViews(SessionContext ctx, List<CollectionInfo> infos) {
		return infos.stream().map(i -> toView(ctx, i)).toList();
	}

	default CollectionDetailResponse toDetail(SessionContext ctx, CollectionDetail detail) {
		return new CollectionDetailResponse(toView(ctx, detail.collection()),
				detail.parents().stream().map(p -> new CollectionParentResponse(p.getId(), p.getName())).toList(),
				toViews(ctx, detail.children()), detail.entryIds());
	}

	default NewCollection toNewCollection(SessionContext ctx, CollectionCreateRequest request) {
		return new NewCollection(request.name(), request.description(), request.parentIds(), request.entryIds(),
				request.childIds(), ctx.fullAccess() ? HiddenFlag.parse(request.hidden()) : null);
	}

	default CollectionEdit toEdit(SessionContext ctx, CollectionUpdateRequest request) {
		return new CollectionEdit(request.has("name"), request.getName(), request.has("description"),
				request.getDescription(), request.getParentIds());
	}

}
