package kr.teamagent.idea.service;

import java.util.List;

import kr.teamagent.common.CommonVO;
import lombok.Getter;
import lombok.Setter;

/**
 * 아이디어 (TB_IDEA)
 * 구분: 공통코드 ID000002
 */
@Getter
@Setter
public class IdeaVO extends CommonVO {
    private static final long serialVersionUID = 1L;

    private String ideaId;
    private String ideaTypeCd;
    private String agentId;
    private String agentNm;
    private String title;
    private String content;
    private String statusCd;
    private Integer likeCnt;
    private Integer commentCnt;
    /** 로그인 사용자의 추천 여부 (Y/N) */
    private String likedYn;
    /** 로그인 사용자가 아이디어 관리자(관리자 역할)인지 (Y/N) — 관리자는 모든 글을 삭제할 수 있다 */
    private String adminYn;
    private String createDt;
    private String modifyDt;
    private String createId;
    private String createNm;
    private String modifyId;

    /** 조회 조건 — 구분 코드 */
    private String searchTypeCd;

    /** 첨부파일 목록 (상세) */
    private List<IdeaFileVO> fileList;
    /** 수정 시 삭제할 첨부파일 ID */
    private List<String> deleteFileIds;

    /** 아이디어 첨부파일 (TB_IDEA_FILE) */
    @Getter
    @Setter
    public static class IdeaFileVO {
        private String ideaFileId;
        private String ideaId;
        private String filePath;
        private String fileNm;
        private Long fileSize;
        private String fileType;
        private String createDt;
        private String createId;
    }

    /** 공통코드 항목 (구분·진행상태 선택 목록) */
    @Getter
    @Setter
    public static class IdeaCodeVO {
        private String codeId;
        private String codeNm;
    }

    @Getter
    @Setter
    public static class IdeaCommentVO {
        private String commentId;
        private String ideaId;
        private String parentId;
        private String content;
        private String createId;
        private String createNm;
        /** 작성자 프로필 사진 스토리지 경로 — 화면에는 내려주지 않고 profileImgUrl로 바꿔 준다 */
        private String profileImgPath;
        /** 작성자 프로필 사진 조회용 presigned URL (없으면 "") */
        private String profileImgUrl;
        private String createDt;
        /** 수정일시 — 수정한 적 없으면 null (등록 시에는 채우지 않는다) */
        private String modifyDt;
        private String modifyId;
        private int depth;
        private int sortOrd;
        private boolean richText;
    }
}
