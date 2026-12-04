package kr.teamagent.idea.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.HtmlUtils;

import com.amazonaws.SdkClientException;
import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.model.ObjectMetadata;

import kr.teamagent.common.system.service.impl.FileServiceImpl;
import kr.teamagent.common.util.CommonUtil;
import kr.teamagent.common.util.KeyGenerate;
import kr.teamagent.common.util.PropertyUtil;
import kr.teamagent.common.util.SessionUtil;
import kr.teamagent.idea.service.IdeaVO;
import kr.teamagent.idea.service.IdeaVO.IdeaCommentVO;
import kr.teamagent.idea.service.IdeaVO.IdeaCodeVO;
import kr.teamagent.common.util.service.FileVO;
import kr.teamagent.idea.service.IdeaVO.IdeaFileVO;
import kr.teamagent.inq.service.impl.BoardMentionService;

/**
 * 아이디어 / 아이디어 관리 (TB_IDEA · TB_IDEA_LIKE · TB_IDEA_FILE)
 * - 구분: 공통코드 ID000002, 진행상태: 공통코드 ID000001
 * - 사용자 수정·삭제: 본인 글 + 관리자 코멘트 전
 * - 관리자: 진행상태·코멘트 저장, 모든 글 삭제
 * - 이 프로젝트는 @Transactional이 동작하지 않으므로(tx:annotation-driven 미사용) 여러 건 저장은 transactionTemplate으로 묶고,
 *   S3 파일은 DB 실패 시 업로드분을 지우고, 삭제는 커밋 후에 지운다
 *   (메뉴 권한(TB_ROLE_MENU) 검사는 권한관리 연동 시 추가)
 */
@Service
public class IdeaServiceImpl extends EgovAbstractServiceImpl {

    private static final Logger log = LoggerFactory.getLogger(IdeaServiceImpl.class);

    /** 목록 페이지 크기 (화면과 동일) */
    public static final int PAGE_SIZE = 15;
    private static final int MAX_TEXT_LENGTH = 8_000;
    private static final int MAX_COMMENT_LENGTH = 3_000;
    private static final int COMMENT_MAX_DEPTH = 3;
    /** 댓글 ID 접두사 (Idea Comment) — 예: IC000001 */
    private static final String COMMENT_ID_PREFIX = "IC";
    private static final String COMMENT_HTML_PREFIX = "<!-- idea-comment:html -->";
    private static final Pattern HTML_TAG = Pattern.compile("<[/?]?[A-Za-z](?:[^<>\"']|\"[^\"]*\"|'[^']*')*+>");

    /** 첨부파일 1개당 최대 크기 20MB */
    private static final long MAX_FILE_SIZE = 20L * 1024 * 1024;

    public static final String CODE_GRP_TYPE = "ID000002";
    private static final String TYPE_CD_AGENT = "001";
    private static final String STATUS_CD_DEFAULT = "001";

    @Autowired
    private IdeaDAO ideaDAO;

    @Autowired
    private BoardMentionService boardMentionService;

    @Autowired
    private KeyGenerate keyGenerate;

    @Autowired
    private AmazonS3 amazonS3;

    @Autowired
    private FileServiceImpl fileService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    /* ===================== 조회 ===================== */

    public Map<String, Object> selectIdeaList(IdeaVO searchVO) throws Exception {
        int pageIndex = searchVO.getPageIndex() > 0 ? searchVO.getPageIndex() : 1;
        searchVO.setFirstIndex((pageIndex - 1) * PAGE_SIZE);
        searchVO.setRecordCountPerPage(PAGE_SIZE);

        Map<String, Object> result = new HashMap<>();
        result.put("dataList", ideaDAO.selectIdeaList(searchVO));
        result.put("totalCnt", ideaDAO.selectIdeaListCnt(searchVO));
        return result;
    }

    public IdeaVO selectIdeaDetail(IdeaVO searchVO) throws Exception {
        searchVO.setUserId(SessionUtil.getUserId());
        IdeaVO detail = ideaDAO.selectIdeaDetail(searchVO);
        if (detail == null) {
            return null;
        }
        List<IdeaFileVO> fileList = ideaDAO.selectIdeaFileList(detail.getIdeaId());
        // 스토리지 경로는 화면에 내려주지 않음 (미리보기는 filePreview.do로)
        fileList.forEach((file) -> file.setFilePath(null));
        detail.setFileList(fileList);
        return detail;
    }

    public List<IdeaCommentVO> selectComments(String ideaId) throws Exception {
        List<IdeaCommentVO> comments = ideaDAO.selectComments(ideaId);
        for (IdeaCommentVO comment : comments) {
            String content = comment.getContent();
            if (content.startsWith(COMMENT_HTML_PREFIX)) {
                comment.setContent(content.substring(COMMENT_HTML_PREFIX.length()));
            } else {
                comment.setContent(plainCommentHtml(content));
            }
        }
        return comments;
    }

    public void saveComment(IdeaCommentVO comment) {
        String content = CommonUtil.nullToBlank(comment.getContent()).trim();
        // Older clients submit plain text. Store it as escaped HTML without reinterpreting tags.
        String html = comment.isRichText() ? content : plainCommentHtml(content);
        if (!hasRichTextContent(html)) {
            throw new IllegalArgumentException("댓글 내용을 입력해 주세요.");
        }
        String commentText = Jsoup.parseBodyFragment(html).body().wholeText();
        if (commentText.codePointCount(0, commentText.length()) > MAX_COMMENT_LENGTH) {
            throw new IllegalArgumentException("댓글과 답글은 최대 3,000자까지 입력할 수 있습니다.");
        }
        comment.setContent(COMMENT_HTML_PREFIX + html);
        comment.setCreateId(SessionUtil.getUserId());

        inTransaction(() -> {
            lockCommentIdea(comment);
            List<IdeaCommentVO> comments = ideaDAO.selectComments(comment.getIdeaId());
            if (!CommonUtil.isEmpty(comment.getCommentId())) {
                String previousText = comments.stream()
                        .filter(row -> comment.getCommentId().equals(row.getCommentId()))
                        .map(row -> BoardMentionService.htmlText(row.getContent()))
                        .findFirst().orElse("");
                if (ideaDAO.updateComment(comment) == 0) {
                    throw new IllegalArgumentException("본인이 작성한 댓글만 수정할 수 있습니다.");
                }
                boardMentionService.notifyNewMentions(commentText, previousText, comment.getCommentId(), null);
                return;
            }
            if (CommonUtil.isEmpty(comment.getParentId())) {
                comment.setParentId(null);
                comment.setDepth(1);
            } else {
                IdeaCommentVO parent = comments.stream()
                        .filter(row -> row.getCommentId().equals(comment.getParentId()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("답글을 달 댓글을 찾을 수 없습니다."));
                comment.setDepth(Math.min(parent.getDepth() + 1, COMMENT_MAX_DEPTH));
            }
            int lastSortOrder = comments.stream()
                    .filter(row -> java.util.Objects.equals(row.getParentId(), comment.getParentId()))
                    .mapToInt(IdeaCommentVO::getSortOrd)
                    .max().orElse(0);
            comment.setSortOrd(lastSortOrder + 1);
            comment.setCommentId(CommonUtil.generateTableKey(COMMENT_ID_PREFIX, ideaDAO.selectMaxCommentId(COMMENT_ID_PREFIX)));
            ideaDAO.insertComment(comment);
            boardMentionService.notifyNewMentions(commentText, "", comment.getCommentId(), null);
        });
    }

    private String plainCommentHtml(String content) {
        return "<p>" + HtmlUtils.htmlEscape(content).replaceAll("\\r\\n?|\\n", "<br>") + "</p>";
    }

    /** 에디터 빈 값(&lt;p&gt;&lt;/p&gt; 등) 검사 — 텍스트·이미지·표 셀 중 하나라도 있으면 내용 있음 */
    public static boolean hasRichTextContent(String html) {
        Document document = Jsoup.parseBodyFragment(html);
        return !document.text().isBlank() || !document.select("img[src], table tr > th, table tr > td").isEmpty();
    }

    public void deleteComment(IdeaCommentVO comment) {
        inTransaction(() -> {
            lockCommentIdea(comment);
            List<IdeaCommentVO> comments = ideaDAO.selectComments(comment.getIdeaId());
            String userId = SessionUtil.getUserId();
            IdeaCommentVO target = comments.stream()
                    .filter(row -> row.getCommentId().equals(comment.getCommentId())
                            && userId.equals(row.getCreateId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("본인이 작성한 댓글만 삭제할 수 있습니다."));

            Map<String, List<IdeaCommentVO>> childrenByParent = new HashMap<>();
            for (IdeaCommentVO row : comments) {
                childrenByParent.computeIfAbsent(row.getParentId(), ignored -> new ArrayList<>()).add(row);
            }
            List<IdeaCommentVO> branch = new ArrayList<>();
            branch.add(target);
            for (int i = 0; i < branch.size(); i++) {
                branch.addAll(childrenByParent.getOrDefault(branch.get(i).getCommentId(), List.of()));
            }
            for (int i = branch.size() - 1; i >= 0; i--) {
                IdeaCommentVO row = branch.get(i);
                row.setModifyId(userId);
                ideaDAO.deleteComment(row);
            }
        });
    }

    private void lockCommentIdea(IdeaCommentVO comment) throws Exception {
        String ideaId = ideaDAO.lockActiveIdea(comment.getIdeaId());
        if (ideaId == null) {
            throw new IllegalArgumentException("아이디어를 찾을 수 없습니다.");
        }
        comment.setIdeaId(ideaId);
    }

    /* ===================== 사용자: 등록·수정·삭제·추천 ===================== */

    public String saveIdea(IdeaVO ideaVO, List<MultipartFile> files) throws Exception {
        String userId = SessionUtil.getUserId();
        validateIdeaForm(ideaVO);
        validateFiles(files);
        if (CommonUtil.isNotEmpty(ideaVO.getIdeaId())) {
            selectIdeaForWrite(ideaVO.getIdeaId(), userId);
        }

        List<String> uploadedKeys = new ArrayList<>();
        List<String> removedKeys = new ArrayList<>();
        try {
            inTransaction(() -> {
                if (CommonUtil.isEmpty(ideaVO.getIdeaId())) {
                    ideaVO.setIdeaId(keyGenerate.generateTableKey("ID", "TB_IDEA", "IDEA_ID"));
                    ideaVO.setStatusCd(STATUS_CD_DEFAULT);
                    ideaVO.setCreateId(userId);
                    ideaDAO.insertIdea(ideaVO);
                } else {
                    ideaVO.setModifyId(userId);
                    ideaDAO.updateIdea(ideaVO);
                    removedKeys.addAll(deleteFiles(ideaVO.getIdeaId(), ideaVO.getDeleteFileIds()));
                }
                uploadFiles(ideaVO.getIdeaId(), files, userId, uploadedKeys);
            });
        } catch (RuntimeException e) {
            // DB는 롤백됨 — 이번에 올린 S3 파일 정리
            uploadedKeys.forEach((key) -> fileService.deleteStorageObjectByKey(key));
            throw e;
        }
        removedKeys.forEach((key) -> fileService.deleteStorageObjectByKey(key));
        return ideaVO.getIdeaId();
    }

    public void deleteIdea(IdeaVO ideaVO) throws Exception {
        IdeaVO saved = selectIdeaForWrite(ideaVO.getIdeaId(), SessionUtil.getUserId());
        deleteIdeaAll(saved.getIdeaId());
    }

    /** 추천 토글 — 1인 1회, 추천수는 TB_IDEA_LIKE 합계로 다시 계산 */
    public IdeaVO toggleIdeaLike(IdeaVO ideaVO) throws Exception {
        IdeaVO param = new IdeaVO();
        param.setIdeaId(ideaVO.getIdeaId());
        param.setUserId(SessionUtil.getUserId());
        if (ideaDAO.selectIdeaDetail(param) == null) {
            throw new IllegalArgumentException("아이디어를 찾을 수 없습니다.");
        }
        inTransaction(() -> {
            if (ideaDAO.selectIdeaLikeCnt(param) > 0) {
                ideaDAO.deleteIdeaLike(param);
            } else {
                ideaDAO.insertIdeaLike(param);
            }
            ideaDAO.updateIdeaLikeCnt(param.getIdeaId());
        });
        IdeaVO detail = ideaDAO.selectIdeaDetail(param);
        IdeaVO result = new IdeaVO();
        result.setIdeaId(detail.getIdeaId());
        result.setLikeCnt(detail.getLikeCnt());
        result.setLikedYn(detail.getLikedYn());
        return result;
    }

    /* ===================== 첨부파일 ===================== */

    public Map<String, Object> selectIdeaFilePreview(String ideaFileId) throws Exception {
        IdeaFileVO file = requireIdeaFile(ideaFileId);
        FileVO preview = new FileVO();
        preview.setFilePath(file.getFilePath());
        preview.setFileName(file.getFileNm());
        preview.setFileType(file.getFileType());
        return fileService.createViewPresignedUrlForStorageObject(preview);
    }

    private IdeaFileVO requireIdeaFile(String ideaFileId) throws Exception {
        IdeaFileVO file = ideaDAO.selectIdeaFile(ideaFileId);
        if (file == null) {
            throw new IllegalArgumentException("첨부파일을 찾을 수 없습니다.");
        }
        return file;
    }

    /* ===================== 내부 ===================== */

    private IdeaVO selectIdeaForWrite(String ideaId, String userId) throws Exception {
        IdeaVO param = new IdeaVO();
        param.setIdeaId(ideaId);
        IdeaVO saved = CommonUtil.isEmpty(ideaId) ? null : ideaDAO.selectIdeaDetail(param);
        if (saved == null) {
            throw new IllegalArgumentException("아이디어를 찾을 수 없습니다.");
        }
        if (!saved.getCreateId().equals(userId)) {
            throw new IllegalArgumentException("본인이 작성한 글만 수정·삭제할 수 있습니다.");
        }
        return saved;
    }

    /** 필수값 검사 + 구분이 '에이전트'일 때만 에이전트 저장 */
    private void validateIdeaForm(IdeaVO ideaVO) throws Exception {
        List<IdeaCodeVO> typeList = ideaDAO.selectIdeaCodeList(CODE_GRP_TYPE);
        IdeaCodeVO type = typeList.stream()
                .filter((code) -> code.getCodeId().equals(ideaVO.getIdeaTypeCd()))
                .findFirst()
                .orElse(null);
        if (type == null) {
            throw new IllegalArgumentException("구분을 선택해주세요.");
        }
        if (TYPE_CD_AGENT.equals(type.getCodeId())) {
            if (CommonUtil.isEmpty(ideaVO.getAgentId())) {
                throw new IllegalArgumentException("에이전트를 선택해주세요.");
            }
        } else {
            ideaVO.setAgentId(null);
        }
        if (CommonUtil.isEmpty(CommonUtil.nullToBlank(ideaVO.getTitle()).trim())) {
            throw new IllegalArgumentException("제목을 입력해주세요.");
        }
        if (CommonUtil.isEmpty(CommonUtil.nullToBlank(ideaVO.getContent()).trim())) {
            throw new IllegalArgumentException("내용을 입력해주세요.");
        }
        validateTextLength(ideaVO.getContent(), "아이디어 내용");
        ideaVO.setTitle(ideaVO.getTitle().trim());
    }

    private void validateTextLength(String html, String fieldName) {
        String text = HtmlUtils.htmlUnescape(HTML_TAG.matcher(html).replaceAll(""));
        if (text.codePointCount(0, text.length()) > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException(fieldName + " 입력은 최대 8,000자까지 입력할 수 있습니다.");
        }
    }

    private void validateFiles(List<MultipartFile> files) {
        if (files == null) {
            return;
        }
        for (MultipartFile file : files) {
            if (file.getSize() > MAX_FILE_SIZE) {
                throw new IllegalArgumentException(file.getOriginalFilename() + ": 최대 20MB까지 첨부할 수 있습니다.");
            }
        }
    }

    /** S3 업로드 후 TB_IDEA_FILE 저장 — 키: idea-file/{ideaId}/{ideaFileId}_{원본파일명}, 올린 키는 uploadedKeys에 기록 */
    private void uploadFiles(String ideaId, List<MultipartFile> files, String userId, List<String> uploadedKeys) throws Exception {
        if (files == null || files.isEmpty()) {
            return;
        }
        String bucket = PropertyUtil.getProperty("aws.s3.bucket");
        for (MultipartFile file : files) {
            if (file.isEmpty()) {
                continue;
            }
            String ideaFileId = keyGenerate.generateTableKey("IL", "TB_IDEA_FILE", "IDEA_FILE_ID");
            String originalFilename = CommonUtil.isEmpty(file.getOriginalFilename()) ? "file" : file.getOriginalFilename();
            String objectKey = "idea-file/" + ideaId + "/" + ideaFileId + "_" + originalFilename;

            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(file.getSize());
            if (CommonUtil.isNotEmpty(file.getContentType())) {
                metadata.setContentType(file.getContentType());
            }
            try {
                amazonS3.putObject(bucket, objectKey, file.getInputStream(), metadata);
            } catch (SdkClientException e) {
                // 인증 정보 없음(로컬 AWS 설정 누락)·네트워크·권한 오류 등 — 원인은 로그로, 화면에는 안내 문구
                log.error("[아이디어] 첨부파일 S3 업로드 실패 key={}", objectKey, e);
                throw new IllegalArgumentException("첨부파일 저장소에 연결하지 못해 파일을 올리지 못했습니다. 관리자에게 문의해주세요.");
            }
            uploadedKeys.add(objectKey);

            IdeaFileVO fileVO = new IdeaFileVO();
            fileVO.setIdeaFileId(ideaFileId);
            fileVO.setIdeaId(ideaId);
            fileVO.setFilePath(objectKey);
            fileVO.setFileNm(originalFilename);
            fileVO.setFileSize(file.getSize());
            fileVO.setFileType(CommonUtil.nullToBlank(file.getContentType()));
            fileVO.setCreateId(userId);
            ideaDAO.insertIdeaFile(fileVO);
        }
    }

    /** 선택한 첨부파일 행 삭제 (해당 아이디어의 파일만) — 지울 S3 키 목록을 돌려줌 (커밋 후 삭제) */
    private List<String> deleteFiles(String ideaId, List<String> deleteFileIds) throws Exception {
        List<String> removedKeys = new ArrayList<>();
        if (deleteFileIds == null || deleteFileIds.isEmpty()) {
            return removedKeys;
        }
        for (String ideaFileId : deleteFileIds) {
            IdeaFileVO file = ideaDAO.selectIdeaFile(ideaFileId);
            if (file == null || !ideaId.equals(file.getIdeaId())) {
                continue;
            }
            ideaDAO.deleteIdeaFile(ideaFileId);
            removedKeys.add(file.getFilePath());
        }
        return removedKeys;
    }

    /**
     * 아이디어 삭제 — 논리 삭제(USE_YN = 'N')
     * 글·추천(TB_IDEA_LIKE)·첨부(TB_IDEA_FILE, S3 파일)는 그대로 보관하고, 모든 조회에서 USE_YN = 'Y'만 보여 준다
     */
    private void deleteIdeaAll(String ideaId) throws Exception {
        IdeaVO param = new IdeaVO();
        param.setIdeaId(ideaId);
        param.setModifyId(SessionUtil.getUserId());
        if (ideaDAO.deleteIdea(param) == 0) {
            throw new IllegalArgumentException("이미 삭제된 아이디어입니다.");
        }
    }

    /** DB 작업 묶음 — 예외가 나면 롤백 (checked 예외는 RuntimeException으로 감싸 그대로 전달) */
    @FunctionalInterface
    private interface TxWork {
        void run() throws Exception;
    }

    private void inTransaction(TxWork work) {
        transactionTemplate.execute((status) -> {
            try {
                work.run();
                return null;
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        });
    }
}
