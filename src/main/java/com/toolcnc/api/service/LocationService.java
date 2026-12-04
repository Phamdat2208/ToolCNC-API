package com.toolcnc.api.service;

import com.toolcnc.api.dto.ProvinceResponse;
import com.toolcnc.api.dto.WardResponse;
import com.toolcnc.api.model.Province;
import com.toolcnc.api.model.Ward;
import com.toolcnc.api.repository.ProvinceRepository;
import com.toolcnc.api.repository.WardRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LocationService {

    private final ProvinceRepository provinceRepository;
    private final WardRepository wardRepository;

    public List<ProvinceResponse> getProvinces() {
        return provinceRepository.findAll().stream()
                .map(this::toProvinceResponse)
                .collect(Collectors.toList());
    }

    public List<WardResponse> getWards(String provinceCode) {
        return wardRepository.findByProvinceCode(provinceCode).stream()
                .map(this::toWardResponse)
                .collect(Collectors.toList());
    }

    private ProvinceResponse toProvinceResponse(Province province) {
        return ProvinceResponse.builder()
                .code(province.getCode())
                .name(province.getName())
                .nameEn(province.getNameEn())
                .fullName(province.getFullName())
                .fullNameEn(province.getFullNameEn())
                .codeName(province.getCodeName())
                .divisionType(province.getDivisionType())
                .phoneCode(province.getPhoneCode())
                .build();
    }

    private WardResponse toWardResponse(Ward ward) {
        return WardResponse.builder()
                .code(ward.getCode())
                .name(ward.getName())
                .nameEn(ward.getNameEn())
                .fullName(ward.getFullName())
                .fullNameEn(ward.getFullNameEn())
                .codeName(ward.getCodeName())
                .divisionType(ward.getDivisionType())
                .provinceCode(ward.getProvince() != null ? ward.getProvince().getCode() : null)
                .build();
    }
}
