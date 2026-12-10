package akuma.whiplash.domains.member.domain.service;

import akuma.whiplash.domains.member.persistence.entity.MemberEntity;
import akuma.whiplash.domains.member.persistence.repository.MemberRepository;
import akuma.whiplash.domains.member.persistence.repository.MemberDeviceRepository;
import akuma.whiplash.global.exception.ApplicationException;
import akuma.whiplash.global.response.code.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberQueryServiceImpl implements MemberQueryService {

    private final MemberRepository memberRepository;
    private final MemberDeviceRepository memberDeviceRepository;

    @Override
    public MemberEntity findById(Long memberId) {
        return memberRepository.findById(memberId)
            .orElseThrow(() -> ApplicationException.from(CommonErrorCode.BAD_REQUEST));
    }

    @Override
    public boolean isDeviceLoggedIn(Long memberId, String deviceId) {
        return memberDeviceRepository.findByMember_IdAndDeviceId(memberId, deviceId)
            .map(device -> device.isLoggedIn())
            .orElse(true);
    }
}
