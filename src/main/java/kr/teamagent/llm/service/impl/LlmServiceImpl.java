package kr.teamagent.llm.service.impl;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import kr.teamagent.common.util.PropertyUtil;
import kr.teamagent.llm.service.LlmVO;

@Service
public class LlmServiceImpl extends EgovAbstractServiceImpl {

    private static final Logger logger = LoggerFactory.getLogger(LlmServiceImpl.class);

    /** 모델 접근 권한에서 항상 허용되는 관리자 권한그룹 */
    private static final String ADMIN_ROLE_ID = "RI000001";

    @Autowired
    LlmDAO llmDAO;

    @Autowired
    private TransactionTemplate transactionTemplate;

    /**
     * LLM 모델 목록 조회
     * @return
     * @throws Exception
     */
    public List<LlmVO> selectLlmList() throws Exception {
        return llmDAO.selectLlmList();
    }

    /**
     * LLM 모델 등록/수정 (다중 테이블 저장)
     * TB_LLM_MDL, TB_LLM_MDL_API, TB_LLM_MDL_PARAM, TB_LLM_MDL_LMT, TB_LLM_MDL_ACCESS
     * @param llmVO
     * @return 저장된 LlmVO (신규 시 modelId 생성됨)
     * @throws Exception
     */
    public LlmVO saveLlm(LlmVO llmVO) throws Exception {

        // RAG LLMConfig가 MAX_TOKENS·CTXT_WIN을 int()로 읽고 1 이상만 허용하므로 NULL·0이 저장되지 않게 막는다
        if (llmVO.getCtxtWin() == null || llmVO.getCtxtWin() <= 0) {
            throw new IllegalArgumentException("컨텍스트 윈도우를 1 이상으로 입력해주세요.");
        }
        if (llmVO.getMaxTokens() == null || llmVO.getMaxTokens() <= 0) {
            throw new IllegalArgumentException("최대 출력 토큰을 1 이상으로 입력해주세요.");
        }

        if (llmVO.getSortOrder() == null) {
            Integer maxSort = llmDAO.selectMaxSortOrder();
            llmVO.setSortOrder(maxSort != null ? maxSort : 1);
        }

        // API 키는 입력했을 때만 암호화해 저장하고, 비우면 SQL이 기존 키를 유지한다
        String apiKey = llmVO.getApiKey();
        llmVO.setApiKey(apiKey == null || apiKey.trim().isEmpty() ? null : encryptApiKey(apiKey.trim()));

        inTransaction(() -> {
            llmDAO.insertModel(llmVO);
            llmDAO.insertModelApi(llmVO);
            llmDAO.insertModelParam(llmVO);
            llmDAO.insertModelLmt(llmVO);

            // 체크한 권한그룹만 Y 로 저장하고 해제된 그룹은 행을 남기지 않는다. 관리자 그룹은 항상 포함한다
            llmDAO.deleteModelAccess(llmVO);
            Set<String> roleIds = new LinkedHashSet<>();
            roleIds.add(ADMIN_ROLE_ID);
            if (llmVO.getRoleIdArr() != null) {
                Arrays.stream(llmVO.getRoleIdArr().split(","))
                        .map(String::trim)
                        .filter(id -> !id.isEmpty())
                        .forEach(roleIds::add);
            }
            for (String roleId : roleIds) {
                Map<String, Object> accessParam = new HashMap<>();
                accessParam.put("modelId", llmVO.getModelId());
                accessParam.put("roleId", roleId);
                accessParam.put("allowedYn", "Y");
                llmDAO.insertModelAccess(accessParam);
            }
        });

        return llmVO;
    }

    /**
     * LLM 모델 삭제 (자식 테이블 역순 삭제 후 부모 삭제)
     * TB_LLM_MDL_ACCESS → TB_LLM_MDL_LMT → TB_LLM_MDL_PARAM → TB_LLM_MDL_API → TB_LLM_MDL
     * @param llmVO modelId 필수
     * @throws Exception
     */
    public void deleteLlm(LlmVO llmVO) throws Exception {
        inTransaction(() -> {
            llmDAO.deleteModelAccess(llmVO);
            llmDAO.deleteModelLmt(llmVO);
            llmDAO.deleteModelParam(llmVO);
            llmDAO.deleteModelApi(llmVO);
            llmDAO.deleteModel(llmVO);
        });
    }

    /**
     * LLM 모델 USE_YN 업데이트
     * @param llmVO modelId, modelUseYn 필수
     * @return 업데이트된 LlmVO
     * @throws Exception
     */
    public LlmVO updateModelUseYn(LlmVO llmVO) throws Exception {
        llmDAO.updateModelUseYn(llmVO);
        return llmVO;
    }

    /**
     * LLM 모델 SORT_ORDER 일괄 업데이트
     * @param orderList [{ modelId, sortOrder }, ...]
     * @throws Exception
     */
    public void updateModelOrder(List<LlmVO> orderList) throws Exception {
        if (orderList != null && !orderList.isEmpty()) {
            llmDAO.updateModelOrder(orderList);
        }
    }

    /**
     * LLM Provider 목록 조회 (옵션용)
     * @return
     * @throws Exception
     */
    public List<LlmVO.LlmProviderVO> selectProviderList() throws Exception {
        return llmDAO.selectProviderList();
    }

    @FunctionalInterface
    private interface TxWork {
        void run() throws Exception;
    }

    /** DB 작업 묶음 — 예외가 나면 롤백 (@Transactional 이 동작하지 않는 프로젝트라 transactionTemplate 사용) */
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

    /** API 키를 AES-256-GCM 으로 암호화한다. 키는 서버 비밀 설정(Globals.llm.apiKey.secret, Base64 32바이트)에서 읽는다 */
    private String encryptApiKey(String plain) throws Exception {
        String secret = PropertyUtil.getProperty("Globals.llm.apiKey.secret");
        if (secret == null || secret.isEmpty()) {
            throw new IllegalArgumentException("API 키 암호화 설정이 없습니다.");
        }
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(Base64.getDecoder().decode(secret), "AES"), new GCMParameterSpec(128, iv));
        byte[] enc = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + enc.length).put(iv).put(enc).array());
    }
}
