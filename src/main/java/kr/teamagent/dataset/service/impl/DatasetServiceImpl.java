package kr.teamagent.dataset.service.impl;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import kr.teamagent.chunkprofile.service.ChunkProfileVO;
import kr.teamagent.chunkprofile.service.impl.ChunkProfileServiceImpl;
import kr.teamagent.common.apilog.service.impl.ApiCallLogServiceImpl;
import kr.teamagent.common.system.service.impl.MenuPermissionServiceImpl;
import kr.teamagent.common.util.CommonUtil;
import kr.teamagent.common.util.KeyGenerate;
import kr.teamagent.common.util.PropertyUtil;
import kr.teamagent.common.util.SessionUtil;
import kr.teamagent.dataset.service.DatasetVO;
import kr.teamagent.dataset.service.DatasetVO.DocIdItem;
import kr.teamagent.dataset.service.DatasetVO.UrlIdItem;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

@Service
public class DatasetServiceImpl extends EgovAbstractServiceImpl {
    private static final Logger logger = LoggerFactory.getLogger(DatasetServiceImpl.class);
    private static final ExecutorService DATASET_BUILD_EXECUTOR = Executors.newFixedThreadPool(5);
    /** TB_DS.DATASET_BUILD_STATUS_CD — 구축 중 / 구축 완료 / 재구축 필요 */
    private static final String MENU_PATH_DOC_DATASET = "/rag-dataset";
    private static final String BUILD_STATUS_BUILDING = "002";
    private static final String BUILD_STATUS_DONE = "003";
    private static final String BUILD_STATUS_REBUILD = "005";

    @Autowired
    private ApiCallLogServiceImpl apiCallLogService;

    @Autowired
    private DatasetDAO datasetDAO;

    @Autowired
    private KeyGenerate keyGenerate;

    @Autowired
    private ChunkProfileServiceImpl chunkProfileService;

    @Autowired
    private MenuPermissionServiceImpl menuPermissionService;

    /**
     * 데이터셋 요약 조회
     * @return
     * @throws Exception
     */
    public DatasetVO selectDatasetSummary() throws Exception {
        return datasetDAO.selectDatasetSummary();
    }

    /**
     * 데이터셋 목록 조회
     * @return
     * @throws Exception
     */
    public List<DatasetVO> selectDatasetList() throws Exception {
        return datasetDAO.selectDatasetList();
    }

    /**
     * 데이터셋 단건 조회
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public DatasetVO selectDataset(DatasetVO datasetVO) throws Exception {
        return datasetDAO.selectDataset(datasetVO);
    }

    /**
     * 데이터셋 매핑 문서 목록 조회
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public List<DocIdItem> selectDsDocList(DatasetVO datasetVO) throws Exception {
        return datasetDAO.selectDsDocList(datasetVO);
    }
    /**
     * 데이터셋 매핑 URL 목록 조회
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public List<UrlIdItem> selectDsUrlList(DatasetVO datasetVO) throws Exception {
        return datasetDAO.selectDsUrlList(datasetVO);
    }
    /**
     * 카테고리 목록 조회
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public List<DatasetVO> selectCategoryList(DatasetVO datasetVO) throws Exception {
        return datasetDAO.selectCategoryList(datasetVO);
    }

    /**
     * 데이터셋 문서 목록 조회
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public List<DatasetVO> selectDatasetDocList(DatasetVO datasetVO) throws Exception {
        return datasetDAO.selectDatasetDocList(datasetVO);
    }

    /**
     * 데이터셋 URL 목록 조회
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public List<DatasetVO> selectDatasetUrlList(DatasetVO datasetVO) throws Exception {
        return datasetDAO.selectDatasetUrlList(datasetVO);
    }
    
    /**
     * 데이터셋 등록/수정
     * @param datasetVO
     * @return 저장된 DatasetVO
     * @throws Exception
     */
    public int saveDataset(DatasetVO datasetVO) throws Exception {
        int result = 0;
        String mode = "insert";
        
        DatasetVO saved = null;
        if (datasetVO.getDatasetId() == null || datasetVO.getDatasetId().trim().isEmpty()) {
            datasetVO.setDatasetId(keyGenerate.generateTableKey("DS", "TB_DS", "DATASET_ID"));
        }else {
            mode = "update";
            saved = datasetDAO.selectDataset(datasetVO);
        }
        applyChunkSetting(datasetVO, saved);
        // 데이터셋 관련 저장
        result += datasetDAO.saveDataset(datasetVO);

        // update 시: 기존 매핑은 항상 삭제 (체크 해제=전체 제거)
        // TB_DS_DOC이 수동 문서 + URL 연결 파일을 모두 관리 (TB_DS_URL 드랍)
        if (mode.equals("update")) {
            datasetDAO.deleteDatasetDoc(datasetVO);
        }

        // 수동 문서 + URL 연결 파일 doc_file_id를 프론트에서 합산하여 전달 → TB_DS_DOC에 일괄 insert
        if (CommonUtil.isNotEmpty(datasetVO.getDocFileIdList())) {
            datasetDAO.saveDsDoc(datasetVO);
        }

        return result;
    }

    /**
     * 청킹 설정 결정 — 화면에서 넘어온 청킹 값은 쓰지 않는다 (데이터셋 모달에서 청킹 옵션 제거).
     * - 새 데이터셋·전환된 데이터셋('Y'): 기본 프로파일 값을 TB_DS 청킹 컬럼에 복사 (실제 청킹은 문서별 프로파일)
     * - 전환 전 데이터셋('N'): 저장된 청킹 값을 그대로 유지. 전체 재구축(init) 때 'Y'로 전환된다
     */
    private void applyChunkSetting(DatasetVO datasetVO, DatasetVO saved) throws Exception {
        if (saved != null && !"Y".equals(saved.getChunkProfUseYn())) {
            datasetVO.setChunkProfUseYn("N");
            datasetVO.setChunkAlgoCd(saved.getChunkAlgoCd());
            datasetVO.setChunkOptJson(saved.getChunkOptJson());
            datasetVO.setChunkSize(saved.getChunkSize());
            datasetVO.setChunkOverlap(saved.getChunkOverlap());
            return;
        }
        ChunkProfileVO def = chunkProfileService.selectDefaultChunkProfile();
        datasetVO.setChunkProfUseYn("Y");
        datasetVO.setChunkAlgoCd(def.getChunkAlgoCd());
        datasetVO.setChunkOptJson(def.getChunkOptJson());
        datasetVO.setChunkSize(def.getChunkSize());
        datasetVO.setChunkOverlap(def.getChunkOverlap());
    }

    /**
     * 저장소 등록 파일을 연결할 수 있는 데이터셋인지 검증 (사용 중이고 구축 중이 아니어야 함)
     * @param datasetIds 데이터셋 ID 목록
     * @throws IllegalArgumentException 연결할 수 없는 데이터셋이 있거나 데이터셋 메뉴 기능 권한이 없을 때
     */
    public void validateAttachableDatasets(List<String> datasetIds) throws Exception {
        if (!datasetIds.isEmpty()) {
            requireDocDatasetFunc();
        }
        for (String datasetId : datasetIds) {
            DatasetVO searchVO = new DatasetVO();
            searchVO.setDatasetId(datasetId);
            DatasetVO ds = datasetDAO.selectDataset(searchVO);
            if (ds == null || !"Y".equals(ds.getUseYn())) {
                throw new IllegalArgumentException("사용할 수 없는 데이터셋입니다. (" + datasetId + ")");
            }
            if (BUILD_STATUS_BUILDING.equals(ds.getDatasetBuildStatusCd())) {
                throw new IllegalArgumentException("구축 중인 데이터셋에는 파일을 추가할 수 없습니다. (" + ds.getDsNm() + ")");
            }
        }
    }

    private void requireDocDatasetFunc() throws Exception {
        if (!menuPermissionService.canFunc(MENU_PATH_DOC_DATASET)) {
            throw new IllegalArgumentException("데이터셋 연결 권한이 없습니다.");
        }
    }

    private List<DocIdItem> toDocIdItems(List<String> docFileIds) {
        List<DocIdItem> docItems = new ArrayList<>();
        for (String docFileId : docFileIds) {
            DocIdItem item = new DocIdItem();
            item.setDocFileId(docFileId);
            docItems.add(item);
        }
        return docItems;
    }

    /**
     * 구축 중(002)으로 표시하고 커밋 후 구축을 비동기로 시작한다.
     * 구축 중 표시는 커밋 전에 해서, 응답을 받은 화면이 바로 상태를 확인해도 구축 중으로 보이게 한다.
     */
    private void startBuildAfterCommit(DatasetVO ds, String updateType, List<String> addDocFileIds, List<String> deleteDocFileIds) throws Exception {
        updateBuildStatus(ds, BUILD_STATUS_BUILDING);
        Runnable startBuild = () -> DATASET_BUILD_EXECUTOR.execute(() -> runBuild(ds, updateType, addDocFileIds, deleteDocFileIds));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    startBuild.run();
                }
            });
        } else {
            startBuild.run();
        }
    }

    /**
     * 저장소 등록 파일을 데이터셋에 연결(TB_DS_DOC)한다. 호출부 트랜잭션에 참여한다.
     * 구축 완료 상태이고 기존 연결 문서가 있는 데이터셋은 구축 중(002)으로 표시하고, 커밋 후 add 구축을 비동기로 시작한다.
     * 그 외(구축 전·재구축 필요·문서 없음)는 연결만 하며, 이후 화면에서 구축할 때 함께 처리된다.
     * @param datasetIds 데이터셋 ID 목록
     * @param docFileIds 새로 등록된 문서 파일 ID 목록
     * @return 구축을 시작한 데이터셋 ID 목록 (화면이 결과를 확인할 대상)
     */
    public List<String> attachDocFilesToDatasets(List<String> datasetIds, List<String> docFileIds) throws Exception {
        List<String> buildDatasetIds = new ArrayList<>();
        List<DocIdItem> docItems = toDocIdItems(docFileIds);
        for (String datasetId : datasetIds) {
            DatasetVO searchVO = new DatasetVO();
            searchVO.setDatasetId(datasetId);
            DatasetVO ds = datasetDAO.selectDataset(searchVO);
            boolean hasDocs = !datasetDAO.selectDsDocList(searchVO).isEmpty();

            searchVO.setDocFileIdList(docItems);
            datasetDAO.saveDsDoc(searchVO);

            if (BUILD_STATUS_DONE.equals(ds.getDatasetBuildStatusCd()) && hasDocs) {
                startBuildAfterCommit(ds, "add", docFileIds, new ArrayList<>());
                buildDatasetIds.add(datasetId);
            }
        }
        return buildDatasetIds;
    }

    /**
     * 저장소 파일의 데이터셋 연결을 해제(TB_DS_DOC 삭제)한다. 호출부 트랜잭션에 참여한다.
     * 사용 중이 아니거나 구축 중인 데이터셋은 건너뛴다(화면 선택지에 없는 데이터셋).
     * 구축 완료 상태이고 남은 문서가 있으면 구축 중(002)으로 표시하고 커밋 후 delete_some 구축을 비동기로 시작한다.
     * 남은 문서가 없으면 재구축 필요(005)로 표시한다.
     * @param datasetIds 연결을 해제할 데이터셋 ID 목록
     * @param docFileIds 문서 파일 ID 목록
     * @return 구축을 시작한 데이터셋 ID 목록 (화면이 결과를 확인할 대상)
     */
    public List<String> detachDocFilesFromDatasets(List<String> datasetIds, List<String> docFileIds) throws Exception {
        List<String> buildDatasetIds = new ArrayList<>();
        if (datasetIds.isEmpty()) {
            return buildDatasetIds;
        }
        requireDocDatasetFunc();
        List<DocIdItem> docItems = toDocIdItems(docFileIds);
        for (String datasetId : datasetIds) {
            DatasetVO searchVO = new DatasetVO();
            searchVO.setDatasetId(datasetId);
            DatasetVO ds = datasetDAO.selectDataset(searchVO);
            if (ds == null || !"Y".equals(ds.getUseYn()) || BUILD_STATUS_BUILDING.equals(ds.getDatasetBuildStatusCd())) {
                continue;
            }
            searchVO.setDocFileIdList(docItems);
            datasetDAO.deleteDsDocByDocFile(searchVO);

            if (!BUILD_STATUS_DONE.equals(ds.getDatasetBuildStatusCd())) {
                continue;
            }
            if (datasetDAO.selectDsDocList(searchVO).isEmpty()) {
                updateBuildStatus(ds, BUILD_STATUS_REBUILD);
            } else {
                startBuildAfterCommit(ds, "delete_some", new ArrayList<>(), docFileIds);
                buildDatasetIds.add(datasetId);
            }
        }
        return buildDatasetIds;
    }

    /**
     * 화면 없이 구축을 수행한다. 스트림을 끝까지 읽고, 실패하면 재구축 필요로 바꾼다.
     * 구축 중 표시는 startBuildAfterCommit이, 완료 상태는 AI 서버가 갱신한다.
     */
    private void runBuild(DatasetVO ds, String updateType, List<String> addDocFileIds, List<String> deleteDocFileIds) {
        String apiUrl = PropertyUtil.getProperty("Globals.dataset.build.apiUrl");
        boolean success = false;
        if (CommonUtil.isEmpty(apiUrl)) {
            logger.warn("dataset build API URL 미설정 - datasetId={}", ds.getDatasetId());
        } else {
            success = relayDatasetBuildStream(apiUrl, ds.getDatasetId(), updateType, addDocFileIds, deleteDocFileIds, "N", null);
        }
        if (!success) {
            logger.warn("dataset {} build failed - datasetId={}", updateType, ds.getDatasetId());
            try {
                updateBuildStatus(ds, BUILD_STATUS_REBUILD);
            } catch (Exception e) {
                logger.error("dataset build status update failed - datasetId={}", ds.getDatasetId(), e);
            }
        }
    }

    private void updateBuildStatus(DatasetVO ds, String statusCd) throws Exception {
        DatasetVO statusVO = new DatasetVO();
        statusVO.setDatasetId(ds.getDatasetId());
        statusVO.setUseYn(ds.getUseYn());
        statusVO.setDatasetBuildStatusCd(statusCd);
        if (datasetDAO.updateDataSetStatus(statusVO) != 1) {
            logger.warn("dataset build status not updated - datasetId={}, statusCd={}", ds.getDatasetId(), statusCd);
        }
    }

    /**
     * 선택한 문서의 청킹 프로파일 분포 (데이터셋 모달 안내용)
     * @param datasetVO docFileIdList
     * @return 프로파일별 문서 수. profId 가 null 인 행 = 아직 판정 안 된 문서
     */
    public List<ChunkProfileVO> selectDocProfDist(DatasetVO datasetVO) throws Exception {
        List<String> docFileIds = new ArrayList<>();
        if (datasetVO != null && datasetVO.getDocFileIdList() != null) {
            for (DocIdItem item : datasetVO.getDocFileIdList()) {
                if (item != null && CommonUtil.isNotEmpty(item.getDocFileId())) {
                    docFileIds.add(item.getDocFileId());
                }
            }
        }
        return chunkProfileService.selectDocProfDist(docFileIds);
    }

    /**
     * 데이터셋 수정
     * @param datasetVO
     * @return 수정된 DatasetVO
     * @throws Exception
     */
    public int updateDataSetStatus(DatasetVO datasetVO) throws Exception {
        int result =datasetDAO.updateDataSetStatus(datasetVO);
        return result;
    }

    /**
     * 데이터셋 삭제
     * @param datasetVO
     * @throws Exception
     */
    public int deleteDataset(DatasetVO datasetVO) throws Exception {
        int result = 0;
        // TB_DS_DOC이 수동 문서 + URL 연결 파일을 모두 관리하므로 한 번에 삭제
        result += datasetDAO.deleteDatasetDoc(datasetVO);
        // 데이터셋 삭제
        result += datasetDAO.deleteDataset(datasetVO);
        // 데이터셋 전처리 삭제
        result += datasetDAO.deleteDatasetPreproc(datasetVO);

        // 데이터셋 삭제 API 호출
        String apiUrl = PropertyUtil.getProperty("Globals.dataset.delete.apiUrl");
        if (CommonUtil.isNotEmpty(apiUrl) && datasetVO != null && CommonUtil.isNotEmpty(datasetVO.getDatasetId())) {
            String datasetId = datasetVO.getDatasetId();

            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS)
                    .build();

            Map<String, Object> params = new HashMap<>();
            params.put("dataset_id", datasetId);

            String jsonBody = new com.google.gson.Gson().toJson(params);
            RequestBody body = RequestBody.create(jsonBody, okhttp3.MediaType.get("application/json; charset=utf-8"));

            Request request = new Request.Builder()
                    .url(apiUrl)
                    .post(body)
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Accept", "application/json")
                    .build();

            // DB 삭제는 이미 수행되었으므로, 외부 API 실패는 예외로 전체 트랜잭션을 깨지 않도록 로그만 남긴다.
            try (okhttp3.Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    logger.warn("dataset delete API 호출 실패 - datasetId={}, apiUrl={}, status={}", datasetId, apiUrl, response.code());
                }
            } catch (Exception e) {
                logger.warn("dataset delete API 호출 오류 - datasetId={}, message={}", datasetId, e.getMessage());
            }
        }
        return result;
    }

    /**
     * 데이터셋 매핑 이력 목록 조회
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public List<DatasetVO> selectDsHistList(DatasetVO datasetVO) throws Exception {
        if (datasetVO == null) {
            return java.util.Collections.emptyList();
        }
        
        int page = datasetVO.getPage() == null ? 1 : datasetVO.getPage();
        int pageSize = datasetVO.getPageSize() == null ? 5 : datasetVO.getPageSize();
        int offset = (page - 1) * pageSize;
        
        // MyBatis SQL에서 LIMIT offset, pageSize를 사용하기 위해 page/pageSize/offset 보정
        datasetVO.setPage(page);
        datasetVO.setPageSize(pageSize);
        datasetVO.setOffset(offset);
        return datasetDAO.selectDsHistList(datasetVO);
    }

    /**
     * 데이터셋 매핑 이력 목록 카운트 조회
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public int selectDsHistListCnt(DatasetVO datasetVO) throws Exception {
        return datasetDAO.selectDsHistListCnt(datasetVO);
    }

    /**
     * 데이터셋 변경 이력 삭제
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public int deleteDocDatasetHistory(DatasetVO datasetVO) throws Exception {
        return datasetDAO.deleteDocDatasetHistory(datasetVO);
    }

    /**
     * 데이터셋 변경 이력 등록
     * @param datasetVO
     * @return
     * @throws Exception
     */
    public int insertDocDatasetHistory(DatasetVO datasetVO) throws Exception {
        datasetVO.setHistId(keyGenerate.generateTableKey("HI", "TB_DS_HIST", "HIST_ID"));
        datasetVO.setDelYn("N");
        datasetVO.setCreateUserId(SessionUtil.getUserId());
        datasetVO.setModifyUserId(SessionUtil.getUserId());
        return datasetDAO.insertDocDatasetHistory(datasetVO);
    }

    /**
     * 데이터셋 검색 테스트 (외부 query_test API 호출)
     * @param datasetVO datasetId, query, topK(선택), smlThreshold(선택)
     * @return 파싱된 검색 결과 목록 (JSON 배열)
     * @throws Exception URL 미설정·HTTP 실패·응답 파싱 실패 시
     */
    public List<Map<String, Object>> testDataSet(DatasetVO datasetVO) throws Exception {
        String apiUrl = PropertyUtil.getProperty("Globals.dataset.test.apiUrl");
        if (CommonUtil.isEmpty(apiUrl)) {
            throw new IllegalStateException("dataset test API URL이 설정되지 않았습니다.");
        }
        if (datasetVO == null || CommonUtil.isEmpty(datasetVO.getDatasetId())) {
            throw new IllegalArgumentException("datasetId가 없습니다.");
        }
        if (CommonUtil.isEmpty(datasetVO.getQuery())) {
            throw new IllegalArgumentException("query가 없습니다.");
        }

        int topK = datasetVO.getTopK() != null ? datasetVO.getTopK() : 5;
        BigDecimal sml = datasetVO.getSmlThreshold() != null ? datasetVO.getSmlThreshold() : new BigDecimal("0.05");

        Map<String, Object> params = new HashMap<>();
        params.put("dataset_id", datasetVO.getDatasetId());
        params.put("query", datasetVO.getQuery());
        params.put("top_k", topK);
        params.put("sml_threshold", sml);

        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build();

        String jsonBody = new Gson().toJson(params);
        RequestBody body = RequestBody.create(jsonBody, okhttp3.MediaType.get("application/json; charset=utf-8"));
        Request request = new Request.Builder()
                .url(apiUrl)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "application/json")
                .build();

        long startMs = System.currentTimeMillis();
        try (okhttp3.Response response = client.newCall(request).execute()) {
            okhttp3.ResponseBody respBody = response.body();
            String respStr = respBody != null ? respBody.string() : "";
            int respMs = (int) Math.min(System.currentTimeMillis() - startMs, Integer.MAX_VALUE);
            if (!response.isSuccessful()) {
                logger.warn("dataset test API 실패 - datasetId={}, status={}, body={}", datasetVO.getDatasetId(), response.code(), respStr);
                apiCallLogService.insertSilently(null, null, apiUrl, "-", "dataset_query", jsonBody, 0, 0, respMs, "N", "HTTP " + response.code(), null);
                throw new Exception("dataset test API 호출 실패: HTTP " + response.code());
            }
            Type listType = new TypeToken<List<Map<String, Object>>>() {
            }.getType();
            List<Map<String, Object>> result = new Gson().fromJson(respStr, listType);
            apiCallLogService.insertSilently(null, null, apiUrl, "-", "dataset_query", jsonBody, 0, 0, respMs, "Y", null, null);
            return result;
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().startsWith("dataset test API 호출 실패")) throw e;
            int respMs = (int) Math.min(System.currentTimeMillis() - startMs, Integer.MAX_VALUE);
            apiCallLogService.insertSilently(null, null, apiUrl, "-", "dataset_query", jsonBody, 0, 0, respMs, "N", e.getMessage(), null);
            throw e;
        }
    }

    /**
     * 데이터셋 구축 시작 API 호출 후 SSE를 화면으로 중계
     * @param datasetId 저장된 데이터셋 ID
     * @return SseEmitter
     */
    public SseEmitter streamDatasetBuild(String datasetId, String updateType, List<String> addDocFileIds, List<String> deleteDocFileIds, String vectorDiffYn) {
        SseEmitter emitter = new SseEmitter(0L);
        String apiUrl = PropertyUtil.getProperty("Globals.dataset.build.apiUrl");

        if (CommonUtil.isEmpty(datasetId)) {
            sendSseEvent(emitter, "error", buildErrorData("datasetId가 없습니다."));
            emitter.complete();
            return emitter;
        }
        if (CommonUtil.isEmpty(apiUrl)) {
            sendSseEvent(emitter, "error", buildErrorData("dataset build API URL이 설정되지 않았습니다."));
            emitter.complete();
            return emitter;
        }
        // 전체 재구축(init)이면 청킹 프로파일 방식으로 전환한다 (전환 전 'N' 데이터셋만 해당).
        // add·replace_all·delete_some 은 일부 문서만 다시 넣으므로 전환하지 않는다 — 한 데이터셋 안에 청킹 방식이 섞이지 않게
        if ("init".equals(updateType)) {
            try {
                DatasetVO convertVO = new DatasetVO();
                convertVO.setDatasetId(datasetId);
                if (datasetDAO.convertDatasetToChunkProfile(convertVO) > 0) {
                    logger.info("dataset converted to chunk profile - datasetId={}", datasetId);
                }
            } catch (Exception e) {
                logger.error("dataset chunk profile convert failed - datasetId={}", datasetId, e);
                sendSseEvent(emitter, "error", buildErrorData("청킹 프로파일 전환에 실패했습니다."));
                emitter.complete();
                return emitter;
            }
        }

        emitter.onTimeout(() -> {
            logger.warn("dataset build SSE timeout - datasetId={}", datasetId);
            sendSseEvent(emitter, "error", buildErrorData("dataset build stream timeout"));
            emitter.complete();
        });
        emitter.onError((e) -> logger.warn("dataset build SSE error - datasetId={}, message={}", datasetId, e.getMessage()));
        emitter.onCompletion(() -> logger.info("dataset build SSE complete - datasetId={}", datasetId));

        DATASET_BUILD_EXECUTOR.execute(() -> relayDatasetBuildStream(apiUrl, datasetId, updateType, addDocFileIds, deleteDocFileIds, vectorDiffYn, emitter));
        return emitter;
    }

    /**
     * 데이터셋 구축 스트림 중계
     * @param apiUrl API URL
     * @param datasetId 데이터셋 ID
     * @param emitter SSE emitter (null이면 화면 중계 없이 끝까지 읽기만 한다)
     * @return done 이벤트까지 오류 없이 끝났으면 true
     */
    private boolean relayDatasetBuildStream(String apiUrl, String datasetId, String updateType, List<String> addDocFileIds, List<String> deleteDocFileIds, String vectorDiffYn, SseEmitter emitter) {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(300, TimeUnit.SECONDS)
                .build();

        Map<String, Object> params = new HashMap<>();
        params.put("dataset_id", datasetId);
        params.put("update_type", updateType);
        params.put("add_doc_file_ids", addDocFileIds);
        params.put("delete_doc_file_ids", deleteDocFileIds);
        params.put("vector_diff_yn", vectorDiffYn != null ? vectorDiffYn : "N");
        com.google.gson.Gson gson = new com.google.gson.Gson();
        String jsonBody = gson.toJson(params);
        RequestBody body = RequestBody.create(jsonBody, okhttp3.MediaType.get("application/json; charset=utf-8"));

        Request request = new Request.Builder()
                .url(apiUrl)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "text/event-stream")
                .build();

        // API 호출
        long startMs = System.currentTimeMillis();
        boolean failed = false;
        try (okhttp3.Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                // 에러 발생 시 처리
                int respMs = (int) Math.min(System.currentTimeMillis() - startMs, Integer.MAX_VALUE);
                apiCallLogService.insertSilently(null, null, apiUrl, "-", "dataset_build", jsonBody, 0, 0, respMs, "N", "HTTP " + response.code(), null);
                sendSseEvent(emitter, "error", buildErrorData("dataset build API response error: " + response.code()));
                return false;
            }

            String currentEvent = null;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body().byteStream(), "UTF-8"), 1)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    // event 처리
                    if (line.startsWith("event: ")) {
                        currentEvent = line.substring(7).trim();
                        continue;
                    }
                    // data 처리
                    if (line.startsWith("data: ")) {
                        // eventName 처리
                        String eventName = CommonUtil.isNotEmpty(currentEvent) ? currentEvent : "message";
                        // data 처리
                        String data = line.substring(6).trim();
                        // SSE 이벤트 전송
                        if (!sendSseEvent(emitter, eventName, data)) {
                            return false;
                        }
                        if ("error".equals(eventName) || isFailedStatus(data)) {
                            failed = true;
                        }
                        if ("done".equals(eventName)) {
                            int respMs = (int) Math.min(System.currentTimeMillis() - startMs, Integer.MAX_VALUE);
                            apiCallLogService.insertSilently(null, null, apiUrl, "-", "dataset_build", jsonBody, 0, 0, respMs, failed ? "N" : "Y", failed ? "error event" : null, null);
                            return !failed;
                        }
                    }
                }
            }
        } catch (Exception e) {
            int respMs = (int) Math.min(System.currentTimeMillis() - startMs, Integer.MAX_VALUE);
            apiCallLogService.insertSilently(null, null, apiUrl, "-", "dataset_build", jsonBody, 0, 0, respMs, "N", e.getMessage(), null);
            logger.error("dataset build stream relay error - datasetId={}", datasetId, e);
            sendSseEvent(emitter, "error", buildErrorData("dataset build stream relay error"));
        } finally {
            if (emitter != null) {
                emitter.complete();
            }
        }
        return false;
    }

    /**
     * SSE 이벤트 전송
     * @param emitter SSE emitter
     * @param eventName 이벤트 이름
     * @param data 이벤트 데이터
     * @return 성공 여부
     */
    private boolean sendSseEvent(SseEmitter emitter, String eventName, String data) {
        if (emitter == null) {
            return true;
        }
        try {
            // SSE 이벤트 전송
            emitter.send(SseEmitter.event().name(eventName).data(data));
            return true;
        } catch (Exception e) {
            logger.warn("SSE event send failed - eventName={}, message={}", eventName, e.getMessage());
            return false;
        }
    }

    /** 화면과 같은 기준 — 이벤트 데이터의 status가 error/failed면 실패 */
    private boolean isFailedStatus(String data) {
        try {
            Map<?, ?> parsed = new Gson().fromJson(data, Map.class);
            Object status = parsed != null ? parsed.get("status") : null;
            return "error".equals(status) || "failed".equals(status);
        } catch (com.google.gson.JsonSyntaxException e) {
            return false;
        }
    }

    private String buildErrorData(String message) {
        Map<String, Object> errorData = new HashMap<>();
        errorData.put("status", "error");
        errorData.put("message", message);
        return new com.google.gson.Gson().toJson(errorData);
    }
}
