package com.ecommerce.user.service;


import com.ecommerce.user.dto.UserRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class KeyCloakAdminService {
    @Value("${keycloak.admin.username}")
    private String adminUsername;
    @Value("${keycloak.admin.password}")
    private String adminPassword;
    @Value("${keycloak.admin.server-url}")
    private String keycloakServerUrl;
    @Value("${keycloak.admin.realm}")
    private String realm;
    @Value("${keycloak.admin.client-id}")
    private String clientId;
    @Value("${keycloak.admin.client-uid}")
    private String clientUid;

    private final RestClient restClient;

    /** Spring Boot's builder already has the timeouts from spring.http.clients. */
    public KeyCloakAdminService(RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder.build();
    }

    public String getAdminAccessToken(){
        MultiValueMap<String,String> params= new LinkedMultiValueMap<>();
        params.add("client_id",clientId);
        params.add("username",adminUsername);
        params.add("password",adminPassword);
        params.add("grant_type","password");

        String url=keycloakServerUrl+"/realms/"+realm+"/protocol/openid-connect/token";
        Map<String,Object> response= restClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(params)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return (String) response.get("access_token");
    }

    public String createUser(String token, UserRequest userRequest){
        Map<String,Object> userPayload= new HashMap<>();
        userPayload.put("username",userRequest.getUserName());
        userPayload.put("email",userRequest.getEmail());
        userPayload.put("enabled",true);
        userPayload.put("firstName",userRequest.getFirstName());
        userPayload.put("lastName",userRequest.getLastName());

        Map<String,Object> credential= new HashMap<>();
        credential.put("type","password");
        credential.put("value",userRequest.getPassword());
        credential.put("temporary",false);

        userPayload.put("credentials", List.of(credential));

        String url= keycloakServerUrl + "/admin/realms/" +realm +"/users";
        ResponseEntity<String> response;
        try {
            response= restClient.post()
                    .uri(url)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(userPayload)
                    .retrieve()
                    .toEntity(String.class);
        } catch (HttpClientErrorException.Conflict | HttpClientErrorException.BadRequest e) {
            // The caller's data is at fault (taken user name or email, missing user name), so not a 500.
            throw new ResponseStatusException(e.getStatusCode(), "Keycloak refused the user", e);
        }
        if(!HttpStatus.CREATED.equals(response.getStatusCode())) {
            throw new RuntimeException("Failed to create user in keycloak"+ response.getBody());
        }


        //Extract keycload userid
        URI location=response.getHeaders().getLocation();
        if(location==null) {
            throw new RuntimeException("keycloak did not return location header"+ response.getBody());
        }
        String path=location.getPath();
        return path.substring(path.lastIndexOf("/") + 1);
    }

    public void deleteUser(String token, String userId) {
        String url= keycloakServerUrl + "/admin/realms/" + realm + "/users/" + userId;
        restClient.delete()
                .uri(url)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .toBodilessEntity();
    }

    private Map<String , Object> getRealmRoleRepresentation(String token,
                                                            String roleName){
        String url=keycloakServerUrl+ "/admin/realms/"+
                realm+"/clients/"+clientUid+"/roles/"+roleName;
        return restClient.get()
                .uri(url)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public void assignRealmRoleToUser(String username,
                                      String roleName,
                                      String userId){
        String token= getAdminAccessToken();
        Map<String,Object> roleRep=getRealmRoleRepresentation(
                token,roleName
        );

        String url = keycloakServerUrl + "/admin/realms/" + realm + "/users/"
                + userId + "/role-mappings/clients/" + clientUid;

        ResponseEntity<Void> response =restClient.post()
                .uri(url)
                .headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(List.of(roleRep))
                .retrieve()
                .toBodilessEntity();
        if(!response.getStatusCode().is2xxSuccessful()){
            throw new RuntimeException("Failed to assign role! "+ roleName+
                    "to user "+ username+
                    "HTTP: "+ response.getStatusCode());
        }



    }
}
