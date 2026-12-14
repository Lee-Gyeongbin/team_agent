package kr.teamagent.inq.service.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.servlet.http.HttpServletResponse;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import kr.teamagent.common.CommonVO;
import kr.teamagent.common.system.service.impl.BoardMentionService;
import kr.teamagent.common.system.service.impl.CommonServiceImpl;
import kr.teamagent.common.system.service.impl.FileServiceImpl;
import kr.teamagent.common.system.service.impl.MenuPermissionServiceImpl;
import kr.teamagent.common.util.CommonUtil;
import kr.teamagent.common.util.ExcelUtil;
import kr.teamagent.common.util.KeyGenerate;
import kr.teamagent.common.util.SessionUtil;
import kr.teamagent.common.util.service.FileVO;
import kr.teamagent.inq.service.InqVO;

@Service
public class InqServiceImpl extends EgovAbstractServiceImpl {

    private static final Logger logger = LoggerFactory.getLogger(InqServiceImpl.class);

    /** 공통코드 그룹: 문의하기 구분 / 처리상태 */
    private static final String CAT_GRP_ID = "IS000002";
    private static final String STATUS_GRP_ID = "IS000001";
    /**
     * 구분 '에이전트' / 처리상태의 공통코드 ID — 코드명이 아니라 코드값으로 판단한다
     * 처리상태는 문의(003) → 접수(002) → 답변완료(001) 세 가지만 쓴다. 이 밖의 코드는 화면에 내려주지 않고 선택도 받지 않는다
     */
    private static final String CAT_CD_AGENT = "002";
    private static final String STATUS_CD_DONE = "001";
    private static final String STATUS_CD_RECEIVED = "002";
    private static final String STATUS_CD_WAITING = "003";

    private static final int PAGE_SIZE = 15;
    private static final int MAX_CONTENT_LENGTH = 8_000;
    private static final int MAX_ANSWER_LENGTH = 3_000;
    /** 답변·댓글 최대 단계 (1 = 관리자 답변, 2 = 답글, 3 = 답글의 답글) */
    private static final int ANSR_MAX_DEPTH = 3;
    /** 답변 ID 접두사 (Inq Answer) — 예: IA000001 */
    private static final String ANSR_ID_PREFIX = "IA";
    private static final String ANSR_HTML_PREFIX = "<!-- inq-answer:html -->";
    private static final String MASKED_TITLE = "비밀글입니다.";
    /** 엑셀 변환 시 HTML 여부 판단 — 태그가 하나라도 있으면 HTML로 본다 */
    private static final Pattern HTML_TAG = Pattern.compile("<(?:[a-zA-Z][\\w-]*|/[a-zA-Z][\\w-]*|!--)[^<>]*>");

    /** 문의하기 관리 메뉴 경로 — 알림을 받을 관리자(기능 권한 보유자) 조회와 비밀글 열람 권한(조회 권한) 기준 */
    private static final String MENU_PATH_MANAGE = "/inq-manage";

    /** 엑셀 다운로드 — 시트명·안내문·헤더, 줄바꿈이 있는 긴 글 열(문의 내용·관리자 답변) 인덱스와 너비 */
    private static final String EXCEL_SHEET_NAME = "문의하기목록";
    private static final String EXCEL_GUIDE_TEXT = "※ 목록 조회 결과를 내려받은 파일입니다. 수정 후 업로드하는 용도가 아닌 참고용입니다.";
    private static final String[] EXCEL_HEADERS = {
            "번호", "구분", "에이전트", "제목", "문의 내용", "작성자", "등록일", "처리상태", "관리자 답변", "답변자", "답변일"
    };
    private static final int[] EXCEL_AUTO_GEN_HEADER_COLS = {};
    private static final int[] EXCEL_TEXT_COLS = { 4, 8 };
    private static final int EXCEL_TEXT_COL_WIDTH = 50 * 256;
    /** 엑셀 셀 한 칸에 담을 수 있는 최대 글자 수 */
    private static final int EXCEL_CELL_MAX_LENGTH = 32767;

    /** 알림 유형(공통코드 NF000001) — II: 문의하기(작성자에게), IM: 문의하기 관리(관리자에게) */
    private static final String NOTIFY_TY_USER = "II";
    private static final String NOTIFY_TY_MANAGE = "IM";

    @Autowired
    private InqDAO inqDAO;

    @Autowired
    private KeyGenerate keyGenerate;

    @Autowired
    private FileServiceImpl fileService;

    @Autowired
    private CommonServiceImpl commonService;

    @Autowired
    private MenuPermissionServiceImpl menuPermissionService;

    @Autowired
    private BoardMentionService boardMentionService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    // ── 문의사항 ───────────────────────────────────────────────────────────

    /** 문의사항 목록 조회 — 사용자 화면은 남의 비밀글 제목을 가린다 */
    public Map<String, Object> selectInqList(InqVO searchVO, boolean manage) throws Exception {
        String userId = SessionUtil.getUserId();
        int pageIndex = searchVO.getPageIndex() > 0 ? searchVO.getPageIndex() : 1;
        searchVO.setUserId(userId);
        // 검색어 조회 시 남의 비밀글 포함 여부 — 관리자는 문의하기 화면에서도 비밀글을 열람하므로 검색에도 포함한다
        searchVO.setManageYn(manage || menuPermissionService.canRead(MENU_PATH_MANAGE) ? "Y" : "N");
        searchVO.setFirstIndex((pageIndex - 1) * PAGE_SIZE);
        searchVO.setRecordCountPerPage(PAGE_SIZE);

        List<InqVO> list = inqDAO.selectInqList(searchVO);
        for (InqVO row : list) {
            if (isMasked(row, manage, userId)) {
                maskInq(row);
            }
        }
        Map<String, Object> resultMap = new HashMap<>();
        resultMap.put("dataList", list);
        resultMap.put("totalCnt", inqDAO.selectInqListCnt(searchVO));
        return resultMap;
    }

    /**
     * 문의사항 상세 조회 — 비밀글은 작성자·관리자 화면에만 내용·첨부·답변을 내려준다
     * 문의하기 화면(사용자)에는 답변완료일 때만 답변을 내려준다 (답변완료 → 접수로 되돌리면 숨긴다)
     */
    public Map<String, Object> selectInq(String inqId, boolean manage) throws Exception {
        InqVO row = requireInq(inqId);
        Map<String, Object> resultMap = new HashMap<>();
        if (isMasked(row, manage, SessionUtil.getUserId())) {
            maskInq(row);
            resultMap.put("files", new ArrayList<InqVO.FileVO>());
            resultMap.put("answers", new ArrayList<InqVO.AnsrVO>());
        } else {
            List<InqVO.FileVO> files = inqDAO.selectInqFileList(fileSearch(inqId));
            resultMap.put("files", files);
            boolean showAnswers = manage || STATUS_CD_DONE.equals(row.getStatusCd());
            resultMap.put("answers", showAnswers
                    ? inqDAO.selectInqAnsrList(ansrSearch(inqId)).stream()
                            .filter(a -> Integer.valueOf(1).equals(a.getDepth()))
                            .collect(Collectors.toList())
                    : new ArrayList<InqVO.AnsrVO>());
        }
        resultMap.put("data", row);
        return resultMap;
    }

    /** 문의하기 화면 공통 정보 — 구분·처리상태 코드(구분값 포함)와 목록·답변 정책값을 한 번에 내려준다 */
    public Map<String, Object> selectInqCodeInfo() throws Exception {
        Map<String, Object> resultMap = new HashMap<>();
        List<InqVO.CodeVO> statusList = new ArrayList<>();
        for (InqVO.CodeVO status : inqDAO.selectInqCodeList(STATUS_GRP_ID)) {
            String flag = statusFlagOf(status.getCodeId());
            if (flag != null) {
                status.setFlag(flag);
                statusList.add(status);
            }
        }
        resultMap.put("catList", inqDAO.selectInqCodeList(CAT_GRP_ID));
        resultMap.put("statusList", statusList);
        resultMap.put("agentCatCd", CAT_CD_AGENT);
        resultMap.put("waitingStatusCd", STATUS_CD_WAITING);
        resultMap.put("pageSize", PAGE_SIZE);
        resultMap.put("ansrMaxDepth", ANSR_MAX_DEPTH);
        return resultMap;
    }

    /** 문의사항 엑셀 다운로드(관리자) — 현재 조회 조건 전체를 페이징 없이 한 행에 문의 내용·관리자 답변·처리상태를 담는다 */
    public void downloadInqExcel(InqVO searchVO, HttpServletResponse response) throws Exception {
        searchVO.setManageYn("Y");
        List<InqVO> list = inqDAO.selectInqExcelList(searchVO);
        Map<String, List<InqVO.AnsrVO>> answerMap = new HashMap<>();
        for (InqVO.AnsrVO ansr : inqDAO.selectInqExcelAnsrList(searchVO)) {
            answerMap.computeIfAbsent(ansr.getInqId(), k -> new ArrayList<>()).add(ansr);
        }

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            XSSFSheet sheet = ExcelUtil.createSheetWithHeader(workbook, EXCEL_SHEET_NAME, EXCEL_HEADERS,
                    EXCEL_AUTO_GEN_HEADER_COLS, EXCEL_GUIDE_TEXT);
            XSSFCellStyle rowStyle = ExcelUtil.createDataStyle(workbook);
            XSSFCellStyle textStyle = ExcelUtil.createDataStyle(workbook);
            textStyle.setWrapText(true);

            int rowNum = ExcelUtil.DATA_START_ROW;
            for (InqVO vo : list) {
                writeInqExcelRow(sheet.createRow(rowNum++), vo, answerMap.getOrDefault(vo.getInqId(), new ArrayList<>()), rowStyle, textStyle);
            }
            ExcelUtil.applyDataSheetLayout(sheet, EXCEL_HEADERS.length);
            for (int col : EXCEL_TEXT_COLS) {
                sheet.setColumnWidth(col, EXCEL_TEXT_COL_WIDTH);
            }
            ExcelUtil.writeXlsxResponse(response, workbook);
        }
    }

    /**
     * 엑셀 출력용 — 에디터 HTML을 읽기 쉬운 텍스트로 바꾼다 (한 줄이 길면 POI 컬럼 너비 한도를 넘으므로 블록마다 줄바꿈)
     * - 엔티티(&amp;lt; &amp;amp; 등)는 원래 문자로, 목록은 "• 항목" / "1. 항목", 표는 행마다 "칸 | 칸", 링크는 "글자 (URL)"
     * - 태그가 없는 예전 평문은 그대로 둔다 (평문에 글자로 쓴 엔티티까지 바꾸지 않도록)
     */
    private String stripHtml(String html) {
        String value = CommonUtil.nullToBlank(html);
        if (!HTML_TAG.matcher(value).find()) {
            return value.trim();
        }
        StringBuilder sb = new StringBuilder();
        appendExcelText(Jsoup.parseBodyFragment(value).body(), sb, "");
        return sb.toString()
                .replaceAll("[ \\t]+\\n", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    private void appendExcelText(Node parent, StringBuilder sb, String indent) {
        for (Node node : parent.childNodes()) {
            if (node instanceof TextNode) {
                TextNode text = (TextNode) node;
                // 블록 사이의 공백뿐인 텍스트가 줄 앞에 붙지 않도록
                if (!text.isBlank() || !endsWithLineBreak(sb)) {
                    sb.append(text.text().replace(' ', ' '));
                }
                continue;
            }
            if (!(node instanceof Element)) {
                continue;
            }
            Element el = (Element) node;
            switch (el.normalName()) {
                case "br":
                    sb.append('\n');
                    break;
                case "ul":
                case "ol":
                    appendExcelList(el, sb, indent);
                    break;
                case "table":
                    appendExcelTable(el, sb);
                    break;
                case "pre":
                    breakLine(sb);
                    sb.append(el.wholeText());
                    breakLine(sb);
                    break;
                case "a":
                    appendExcelText(el, sb, indent);
                    String href = el.attr("href");
                    if (!href.isEmpty() && !href.equals(el.text())) {
                        sb.append(" (").append(href).append(')');
                    }
                    break;
                case "img":
                    sb.append("[이미지]");
                    break;
                case "hr":
                    breakLine(sb);
                    sb.append("----");
                    breakLine(sb);
                    break;
                default:
                    boolean block = el.isBlock();
                    if (block) {
                        breakLine(sb);
                    }
                    appendExcelText(el, sb, indent);
                    if (block) {
                        breakLine(sb);
                    }
            }
        }
    }

    /** 목록 — 항목마다 한 줄, 하위 목록은 두 칸 들여쓰기 */
    private void appendExcelList(Element list, StringBuilder sb, String indent) {
        boolean ordered = "ol".equals(list.normalName());
        int no = 1;
        if (ordered && list.attr("start").matches("\\d{1,6}")) {
            no = Integer.parseInt(list.attr("start"));
        }
        for (Element li : list.children()) {
            if (!"li".equals(li.normalName())) {
                continue;
            }
            breakLine(sb);
            sb.append(indent).append(ordered ? (no++) + ". " : "• ");
            StringBuilder item = new StringBuilder();
            appendExcelText(li, item, indent + "  ");
            sb.append(item.toString().trim());
        }
        breakLine(sb);
    }

    /** 표 — 행마다 한 줄, 칸은 " | "로 구분 (칸 안의 줄바꿈은 공백으로) */
    private void appendExcelTable(Element table, StringBuilder sb) {
        breakLine(sb);
        for (Element tr : table.select("tr")) {
            List<String> cells = new ArrayList<>();
            for (Element cell : tr.children()) {
                if (!"td".equals(cell.normalName()) && !"th".equals(cell.normalName())) {
                    continue;
                }
                StringBuilder text = new StringBuilder();
                appendExcelText(cell, text, "");
                cells.add(text.toString().trim().replaceAll("\\s*\\n\\s*", " "));
            }
            sb.append(String.join(" | ", cells)).append('\n');
        }
    }

    private static boolean endsWithLineBreak(StringBuilder sb) {
        return sb.length() == 0 || sb.charAt(sb.length() - 1) == '\n';
    }

    private static void breakLine(StringBuilder sb) {
        if (!endsWithLineBreak(sb)) {
            sb.append('\n');
        }
    }

    private void validateTextLength(String content, boolean html, int maxLength, String message) {
        String text = html ? BoardMentionService.htmlText(content) : content;
        if (text.codePointCount(0, text.length()) > maxLength) {
            throw new IllegalArgumentException(message);
        }
    }

    private String answerExcelText(String content) {
        if (content != null && content.startsWith(ANSR_HTML_PREFIX)) {
            return stripHtml(content.substring(ANSR_HTML_PREFIX.length()));
        }
        return content;
    }

    /** 문의 한 건을 엑셀 한 행으로 만든다 — 관리자 답변만 담는다 */
    private void writeInqExcelRow(Row row, InqVO vo, List<InqVO.AnsrVO> answers, XSSFCellStyle rowStyle, XSSFCellStyle textStyle) {
        List<InqVO.AnsrVO> adminAnswers = answers.stream()
                .filter(a -> Integer.valueOf(1).equals(a.getDepth()))
                .collect(Collectors.toList());
        String[] values = {
                vo.getInqId(), vo.getCatNm(), vo.getAgentNm(), vo.getTitle(), stripHtml(vo.getContent()), vo.getCrtrNm(), vo.getCreateDt(), vo.getStatusNm(),
                adminAnswers.stream().map(a -> answerExcelText(a.getContent())).collect(Collectors.joining("\n\n")),
                adminAnswers.stream().map(a -> CommonUtil.nullToBlank(a.getAnsrUserNm())).collect(Collectors.joining("\n")),
                adminAnswers.stream().map(a -> CommonUtil.nullToBlank(a.getCreateDt())).collect(Collectors.joining("\n"))
        };
        for (int col = 0; col < values.length; col++) {
            boolean text = Arrays.binarySearch(EXCEL_TEXT_COLS, col) >= 0;
            String value = CommonUtil.nullToBlank(values[col]);
            ExcelUtil.applyDataCell(row, col, value.length() > EXCEL_CELL_MAX_LENGTH ? value.substring(0, EXCEL_CELL_MAX_LENGTH) : value,
                    text ? textStyle : rowStyle);
        }
    }

    /** 문의사항 등록/수정 — 수정은 본인 글이며 관리자 답변 등록 전만 가능 */
    public String saveInq(InqVO vo) throws Exception {
        inTransaction(() -> saveInqData(vo));
        return vo.getInqId();
    }

    private void saveInqData(InqVO vo) throws Exception {
        String userId = SessionUtil.getUserId();
        String title = CommonUtil.nullToBlank(vo.getTitle()).trim();
        String content = CommonUtil.nullToBlank(vo.getContent()).trim();
        if (title.isEmpty() || content.isEmpty()) {
            throw new RuntimeException("제목과 내용은 필수입니다.");
        }
        validateTextLength(content, HTML_TAG.matcher(content).find(), MAX_CONTENT_LENGTH,
                "문의 본문은 최대 8,000자까지 입력할 수 있습니다.");
        if (!"Y".equals(vo.getSecretYn()) && !"N".equals(vo.getSecretYn())) {
            throw new RuntimeException("비밀글 여부를 확인해 주세요.");
        }
        vo.setTitle(title);
        vo.setContent(content);
        validateCatAndAgent(vo);
        vo.setCrtrId(userId);

        boolean create = CommonUtil.isEmpty(vo.getInqId());
        if (create) {
            vo.setInqId(keyGenerate.generateTableKey("II", "TB_INQ", "INQ_ID"));
            vo.setStatusCd(STATUS_CD_WAITING);
            requireOne(inqDAO.insertInq(vo), "문의사항 등록에 실패했습니다.");
        } else {
            requireEditable(requireInq(vo.getInqId()), userId);
            requireOne(inqDAO.updateInq(vo), "문의사항 수정에 실패했습니다.");
            deleteInqFiles(vo.getInqId(), vo.getRemoveFileIds());
        }
        insertInqFiles(vo.getInqId(), vo.getFiles(), userId);
        if (create) {
            notifyManagers(vo.getInqId(), "새 문의 등록", currentUserNm() + "님이 새 문의를 등록했습니다.");
        }
    }

    /** 문의사항 삭제 — 사용자 화면은 본인 글·답변 전만, 관리자 화면은 모두 가능. 답변 → 첨부 → 문의 순으로 삭제 */
    public void deleteInq(String inqId, boolean manage) throws Exception {
        List<InqVO.FileVO> files = inqDAO.selectInqFileList(fileSearch(inqId));
        inTransaction(() -> deleteInqData(inqId, manage, files));
        // 스토리지 객체는 DB 삭제가 커밋된 뒤에 지운다
        files.forEach(this::deleteStorageObject);
    }

    private void deleteInqData(String inqId, boolean manage, List<InqVO.FileVO> files) throws Exception {
        InqVO row = requireInq(inqId);
        if (!manage) {
            requireEditable(row, SessionUtil.getUserId());
        }
        List<InqVO.AnsrVO> answers = new ArrayList<>(inqDAO.selectInqAnsrList(ansrSearch(inqId)));
        answers.sort(Comparator.comparing(InqVO.AnsrVO::getDepth).reversed());
        for (InqVO.AnsrVO ansr : answers) {
            requireOne(inqDAO.deleteInqAnsr(ansr), "답변 삭제에 실패했습니다.");
        }
        for (InqVO.FileVO file : files) {
            requireOne(inqDAO.deleteInqFile(file), "첨부파일 삭제에 실패했습니다.");
        }
        requireOne(inqDAO.deleteInq(row), "문의사항 삭제에 실패했습니다.");
    }

    /**
     * 문의사항 처리상태 변경 (관리자 화면) — 접수·답변완료만 고를 수 있고, 문의로 되돌릴 수 없다
     * 답변완료된 문의도 접수로 바꿀 수 있다
     */
    public void updateInqStatus(InqVO vo) throws Exception {
        InqVO inq = requireInq(vo.getInqId());
        boolean selectable = STATUS_CD_RECEIVED.equals(vo.getStatusCd()) || STATUS_CD_DONE.equals(vo.getStatusCd());
        String statusNm = selectable ? inqDAO.selectInqCodeNm(codeParam(STATUS_GRP_ID, "codeId", vo.getStatusCd())) : null;
        if (statusNm == null) {
            throw new RuntimeException("처리상태를 확인해 주세요.");
        }
        requireOne(inqDAO.updateInqStatus(vo), "현재와 같은 처리상태입니다.");
        sendNotify(NOTIFY_TY_USER, inq.getCrtrId(), "처리상태 변경", "작성하신 문의의 처리상태가 '" + statusNm + "'(으)로 변경되었습니다.", inq.getInqId());
    }

    // ── 답변·댓글 ──────────────────────────────────────────────────────────

    /** 답변·댓글 등록/수정 — 관리자 답변(1단계)은 관리자 화면만, 답글은 작성자 본인 또는 관리자 화면 */
    public void saveInqAnsr(InqVO.AnsrVO vo, boolean manage) throws Exception {
        inTransaction(() -> saveInqAnsrData(vo, manage));
    }

    public List<Map<String, String>> selectMentionUsers(String inqId, boolean manage) throws Exception {
        InqVO inquiry = requireInq(inqId);
        if (isMasked(inquiry, manage, SessionUtil.getUserId())) {
            return List.of();
        }
        return boardMentionService.selectMentionCandidates(inquiry);
    }

    private void saveInqAnsrData(InqVO.AnsrVO vo, boolean manage) throws Exception {
        if (!manage) {
            throw new RuntimeException("관리자 화면에서만 답변을 저장할 수 있습니다.");
        }
        inqDAO.lockInqForAnswerSave(vo.getInqId());
        InqVO inq = requireInq(vo.getInqId());
        String content = CommonUtil.nullToBlank(vo.getContent()).trim();
        boolean richText = content.startsWith(ANSR_HTML_PREFIX);
        if (richText) {
            content = content.substring(ANSR_HTML_PREFIX.length());
        }
        if (content.isEmpty()) {
            throw new RuntimeException("내용은 필수입니다.");
        }
        validateTextLength(content, richText, MAX_ANSWER_LENGTH,
                "답변과 답글은 최대 3,000자까지 입력할 수 있습니다.");
        vo.setContent(richText ? ANSR_HTML_PREFIX + content : content);
        String mentionText = richText ? BoardMentionService.htmlText(content) : content;

        if (CommonUtil.isNotEmpty(vo.getAnsrId())) {
            updateAnsrData(vo, inq, mentionText, manage);
        } else {
            insertAnsrData(vo, inq, mentionText);
        }
    }

    /** 답변 수정 — 새로 멘션된 사용자에게만 알림을 보낸다 */
    private void updateAnsrData(InqVO.AnsrVO vo, InqVO inq, String mentionText, boolean manage) throws Exception {
        InqVO.AnsrVO row = requireAnsr(vo.getAnsrId(), vo.getInqId());
        requireAnsrEditable(row, manage);
        String previous = CommonUtil.nullToBlank(row.getContent());
        requireOne(inqDAO.updateInqAnsr(vo), "답변 수정에 실패했습니다.");
        String previousText = previous.startsWith(ANSR_HTML_PREFIX)
                ? BoardMentionService.htmlText(previous.substring(ANSR_HTML_PREFIX.length())) : previous;
        boardMentionService.notifyNewMentions(mentionText, previousText, vo.getAnsrId(), inq);
    }

    /** 관리자 답변 등록 — 첫 답변이면 처리상태를 답변완료로 바꾸고 작성자에게 알린다 */
    private void insertAnsrData(InqVO.AnsrVO vo, InqVO inq, String mentionText) throws Exception {
        if (CommonUtil.isNotEmpty(vo.getUpAnsrId())) {
            throw new RuntimeException("답변은 문의에 직접 등록해야 합니다.");
        }
        List<InqVO.AnsrVO> answers = inqDAO.selectInqAnsrList(ansrSearch(vo.getInqId()));
        vo.setAnsrUserId(SessionUtil.getUserId());
        vo.setUpAnsrId(null);
        vo.setDepth(1);
        vo.setSortOrd(answers.stream()
                .filter(a -> Integer.valueOf(1).equals(a.getDepth()))
                .mapToInt(InqVO.AnsrVO::getSortOrd)
                .max().orElse(0) + 1);
        vo.setAnsrId(CommonUtil.generateTableKey(ANSR_ID_PREFIX, inqDAO.selectMaxInqAnsrId(ANSR_ID_PREFIX)));
        requireOne(inqDAO.insertInqAnsr(vo), "답변 등록에 실패했습니다.");

        boardMentionService.notifyNewMentions(mentionText, "", vo.getAnsrId(), inq);
        changeStatusOnFirstAnswer(inq);
        sendNotify(NOTIFY_TY_USER, inq.getCrtrId(), "문의 답변", "관리자가 작성하신 문의에 답변을 남겼습니다.", inq.getInqId());
    }

    /** 답변·댓글 삭제 — 하위 답글을 먼저 삭제한 뒤 대상을 삭제한다. 처리상태는 되돌리지 않는다 */
    public void deleteInqAnsr(InqVO.AnsrVO vo, boolean manage) throws Exception {
        inTransaction(() -> deleteInqAnsrData(vo, manage));
    }

    private void deleteInqAnsrData(InqVO.AnsrVO vo, boolean manage) throws Exception {
        inqDAO.lockInqForAnswerSave(vo.getInqId());
        InqVO.AnsrVO row = requireAnsr(vo.getAnsrId(), vo.getInqId());
        requireAnsrEditable(row, manage);

        List<InqVO.AnsrVO> targets = new ArrayList<>();
        collectDescendants(inqDAO.selectInqAnsrList(ansrSearch(vo.getInqId())), row.getAnsrId(), targets);
        targets.add(row);
        for (InqVO.AnsrVO target : targets) {
            requireOne(inqDAO.deleteInqAnsr(target), "답변 삭제에 실패했습니다.");
        }
    }

    // ── 첨부파일 ───────────────────────────────────────────────────────────

    /** 첨부파일 업로드 presigned URL — 요청 filePath를 스토리지 키로 사용 */
    public Map<String, Object> createInqFileUploadUrl(InqVO.FileVO vo) throws Exception {
        FileVO req = new FileVO();
        req.setFileName(vo.getFileNm());
        req.setFileType(vo.getFileType());
        if (vo.getFileSize() != null) {
            req.setFileSize(String.valueOf(vo.getFileSize()));
        }
        if (CommonUtil.isNotEmpty(vo.getFilePath())) {
            req.setKey(vo.getFilePath());
        }
        return fileService.createUploadPresignedUrl(req);
    }

    /** 첨부파일 다운로드 URL — 문의사항 열람 권한이 있을 때만 발급 */
    public Map<String, Object> selectInqFileDownloadUrl(String inqFileId, boolean manage) throws Exception {
        InqVO.FileVO file = requireViewableFile(inqFileId, manage);
        FileVO req = new FileVO();
        req.setFilePath(file.getFilePath());
        req.setFileName(file.getFileNm());
        return fileService.createDownloadPresignedUrlForStorageObject(req);
    }

    /** 첨부파일 미리보기 — 문의사항 열람 권한이 있을 때만 발급 (이미지·PDF·텍스트·문서 변환) */
    public Map<String, Object> selectInqFilePreview(String inqFileId, boolean manage) throws Exception {
        InqVO.FileVO file = requireViewableFile(inqFileId, manage);
        FileVO req = new FileVO();
        req.setFilePath(file.getFilePath());
        req.setFileName(file.getFileNm());
        req.setFileType(file.getFileType());
        return fileService.createViewPresignedUrlForStorageObject(req);
    }

    // ── 내부 ──────────────────────────────────────────────────────────────

    private InqVO requireInq(String inqId) throws Exception {
        if (CommonUtil.isEmpty(inqId)) {
            throw new RuntimeException("문의사항을 찾을 수 없습니다.");
        }
        InqVO search = new InqVO();
        search.setInqId(inqId);
        InqVO row = inqDAO.selectInq(search);
        if (row == null) {
            throw new RuntimeException("문의사항을 찾을 수 없습니다.");
        }
        return row;
    }

    /** 첨부파일을 조회하고, 비밀글이면 열람 권한(작성자·관리자 화면)을 확인한다 */
    private InqVO.FileVO requireViewableFile(String inqFileId, boolean manage) throws Exception {
        InqVO.FileVO file = requireFile(inqFileId);
        if (isMasked(requireInq(file.getInqId()), manage, SessionUtil.getUserId())) {
            throw new RuntimeException("열람 권한이 없습니다.");
        }
        return file;
    }

    private InqVO.FileVO requireFile(String inqFileId) throws Exception {
        InqVO.FileVO search = new InqVO.FileVO();
        search.setInqFileId(inqFileId);
        InqVO.FileVO row = inqDAO.selectInqFile(search);
        if (row == null) {
            throw new RuntimeException("첨부파일을 찾을 수 없습니다.");
        }
        return row;
    }

    private InqVO.AnsrVO requireAnsr(String ansrId, String inqId) throws Exception {
        InqVO.AnsrVO search = new InqVO.AnsrVO();
        search.setAnsrId(ansrId);
        InqVO.AnsrVO row = inqDAO.selectInqAnsr(search);
        if (row == null || !row.getInqId().equals(inqId)) {
            throw new RuntimeException("답변을 찾을 수 없습니다.");
        }
        return row;
    }

    /** 본인 글이며 처리상태가 '문의'이고 관리자 답변(DEPTH 1) 등록 전일 때만 수정·삭제할 수 있다 (접수·답변완료 이후는 불가) */
    private void requireEditable(InqVO row, String userId) {
        if (!userId.equals(row.getCrtrId())) {
            throw new RuntimeException("본인이 작성한 글만 수정·삭제할 수 있습니다.");
        }
        if (!STATUS_CD_WAITING.equals(row.getStatusCd()) || "Y".equals(row.getAnswerYn())) {
            throw new RuntimeException("접수 또는 답변완료된 문의는 수정·삭제할 수 없습니다.");
        }
    }

    /** 관리자 화면에서 관리자 답변만 수정하거나 삭제할 수 있다 */
    private void requireAnsrEditable(InqVO.AnsrVO row, boolean manage) {
        if (!manage || !Integer.valueOf(1).equals(row.getDepth())) {
            throw new RuntimeException("관리자 답변만 수정하거나 삭제할 수 있습니다.");
        }
    }

    /**
     * 비밀글을 가릴지 — 작성자 본인과 관리자는 문의하기(사용자) 화면에서도 열람한다
     * 관리자 = 문의관리 화면(/inq-manage) 조회 권한 보유자 (관리자 API의 @RequirePermission과 같은 기준)
     */
    private boolean isMasked(InqVO row, boolean manage, String userId) throws Exception {
        if (manage || !"Y".equals(row.getSecretYn()) || userId.equals(row.getCrtrId())) {
            return false;
        }
        return !menuPermissionService.canRead(MENU_PATH_MANAGE);
    }

    private void maskInq(InqVO row) {
        row.setTitle(MASKED_TITLE);
        row.setContent(null);
        row.setAgentId(null);
        row.setAgentNm(null);
        row.setMaskedYn("Y");
    }

    /** 구분은 공통코드 IS000002에 있어야 하고, 구분이 에이전트일 때만 사용 중인 에이전트를 필수로 받는다 */
    private void validateCatAndAgent(InqVO vo) throws Exception {
        if (inqDAO.selectInqCodeNm(codeParam(CAT_GRP_ID, "codeId", vo.getCatCd())) == null) {
            throw new RuntimeException("구분을 확인해 주세요.");
        }
        if (CAT_CD_AGENT.equals(vo.getCatCd())) {
            if (CommonUtil.isEmpty(vo.getAgentId()) || inqDAO.selectInqAgentCnt(vo.getAgentId()) < 1) {
                throw new RuntimeException("에이전트를 선택해 주세요.");
            }
        } else {
            vo.setAgentId(null);
        }
    }

    /** 첫 관리자 답변 등록 시 처리상태가 문의·접수면 답변완료로 바꾼다 */
    private void changeStatusOnFirstAnswer(InqVO inq) throws Exception {
        if (STATUS_CD_DONE.equals(inq.getStatusCd())) {
            return;
        }
        if (inqDAO.selectInqCodeNm(codeParam(STATUS_GRP_ID, "codeId", STATUS_CD_DONE)) == null) {
            throw new RuntimeException("처리상태 공통코드(답변완료)를 확인해 주세요.");
        }
        InqVO update = new InqVO();
        update.setInqId(inq.getInqId());
        update.setStatusCd(STATUS_CD_DONE);
        inqDAO.updateInqStatus(update);
    }

    private void insertInqFiles(String inqId, List<InqVO.FileVO> files, String userId) throws Exception {
        if (files == null) {
            return;
        }
        for (InqVO.FileVO file : files) {
            if (CommonUtil.isEmpty(file.getFileNm()) || CommonUtil.isEmpty(file.getFilePath()) || file.getFileSize() == null) {
                throw new RuntimeException("첨부파일 정보를 확인해 주세요.");
            }
            file.setInqFileId(keyGenerate.generateTableKey("IF", "TB_INQ_FILE", "INQ_FILE_ID"));
            file.setInqId(inqId);
            file.setCreateId(userId);
            requireOne(inqDAO.insertInqFile(file), "첨부파일 등록에 실패했습니다.");
        }
    }

    private void deleteInqFiles(String inqId, List<String> removeFileIds) throws Exception {
        if (removeFileIds == null) {
            return;
        }
        List<InqVO.FileVO> removed = new ArrayList<>();
        for (String inqFileId : removeFileIds) {
            InqVO.FileVO file = requireFile(inqFileId);
            if (!inqId.equals(file.getInqId())) {
                throw new RuntimeException("첨부파일을 찾을 수 없습니다.");
            }
            requireOne(inqDAO.deleteInqFile(file), "첨부파일 삭제에 실패했습니다.");
            removed.add(file);
        }
        removed.forEach(this::deleteStorageObject);
    }

    /** S3 객체 삭제 — DB 삭제 후 호출하며, 실패해도 업무 처리는 유지하고 경고만 남긴다 */
    private void deleteStorageObject(InqVO.FileVO file) {
        Map<String, Object> result = fileService.deleteStorageObjectByKey(file.getFilePath());
        if (Boolean.FALSE.equals(result.get("successYn"))) {
            logger.warn("[INQ] 스토리지 객체 정리 실패 - inqFileId={}, filePath={}: {}",
                    file.getInqFileId(), file.getFilePath(), result.get("returnMsg"));
        }
    }

    /** 대상 답변과 그 하위 답글을 자식 → 부모 순서로 모은다 */
    private void collectDescendants(List<InqVO.AnsrVO> all, String parentId, List<InqVO.AnsrVO> out) {
        for (InqVO.AnsrVO child : all) {
            if (parentId.equals(child.getUpAnsrId())) {
                collectDescendants(all, child.getAnsrId(), out);
                out.add(child);
            }
        }
    }

    private void requireOne(int count, String message) {
        if (count != 1) {
            throw new RuntimeException(message);
        }
    }

    /** 알림 한 건 발송 — 본인에게는 보내지 않는다. 저장에 실패하면 예외를 그대로 던져 요청이 실패로 응답된다 */
    private void sendNotify(String notifyTyCd, String toUserId, String title, String content, String inqId) throws Exception {
        String fromUserId = SessionUtil.getUserId();
        if (CommonUtil.isEmpty(toUserId) || toUserId.equals(fromUserId)) {
            return;
        }
        CommonVO.NotifyVO notifyVO = new CommonVO.NotifyVO();
        notifyVO.setUserId(toUserId);
        notifyVO.setSendUserId(fromUserId);
        notifyVO.setNotifyTyCd(notifyTyCd);
        notifyVO.setTitle(title);
        notifyVO.setContent(content);
        notifyVO.setRefId(inqId);
        commonService.insertNotify(notifyVO);
    }

    /** 문의하기 관리 기능 권한을 가진 사용자 전원에게 알림 발송 */
    private void notifyManagers(String inqId, String title, String content) throws Exception {
        for (String managerId : inqDAO.selectInqManagerUserIdList(MENU_PATH_MANAGE)) {
            sendNotify(NOTIFY_TY_MANAGE, managerId, title, content, inqId);
        }
    }

    private String currentUserNm() {
        return CommonUtil.nullToBlank(SessionUtil.getUserVO() != null ? SessionUtil.getUserVO().getUserNm() : "");
    }

    /** 처리상태 코드 → 화면 배지 구분값 (화면은 코드값을 직접 알지 못하고 이 값으로 색을 정한다). 쓰지 않는 코드는 null */
    private String statusFlagOf(String statusCd) {
        if (STATUS_CD_DONE.equals(statusCd)) {
            return "DONE";
        }
        if (STATUS_CD_RECEIVED.equals(statusCd)) {
            return "RECEIVED";
        }
        if (STATUS_CD_WAITING.equals(statusCd)) {
            return "WAITING";
        }
        return null;
    }

    private Map<String, Object> codeParam(String codeGrpId, String key, String value) {
        Map<String, Object> param = new HashMap<>();
        param.put("codeGrpId", codeGrpId);
        param.put(key, value);
        return param;
    }

    private InqVO.AnsrVO ansrSearch(String inqId) {
        InqVO.AnsrVO search = new InqVO.AnsrVO();
        search.setInqId(inqId);
        return search;
    }

    private InqVO.FileVO fileSearch(String inqId) {
        InqVO.FileVO search = new InqVO.FileVO();
        search.setInqId(inqId);
        return search;
    }

    /** DB 작업 묶음 — 예외가 나면 롤백 (checked 예외는 RuntimeException으로 감싸 그대로 전달). 이 프로젝트는 @Transactional이 동작하지 않는다 */
    @FunctionalInterface
    private interface TxWork {
        void run() throws Exception;
    }

    private void inTransaction(TxWork work) {
        transactionTemplate.execute(status -> {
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
