package ca.pkay.rcloneexplorer.RemoteConfig

import android.content.Context
import androidx.annotation.StringRes
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.rclone.OptionExampleItem
import ca.pkay.rcloneexplorer.rclone.Provider
import ca.pkay.rcloneexplorer.rclone.ProviderOption
import java.util.Locale

data class LocalizedOptionResources(
    @StringRes val titleRes: Int,
    @StringRes val helpRes: Int,
    @StringRes val hintRes: Int = 0,
    @StringRes val checkboxLabelRes: Int = 0,
    val exampleLabelRes: Map<String, Int> = emptyMap()
)

object RemoteConfigOptionLocalizer {

    internal val PROVIDER_DESCRIPTIONS: Map<String, Int> = mapOf(
        "openlist" to R.string.provider_desc_openlist,
        "webdav" to R.string.provider_desc_webdav,
        "smb" to R.string.provider_desc_smb,
        "onedrive" to R.string.provider_desc_onedrive,
        "drive" to R.string.provider_desc_drive,
        "google photos" to R.string.provider_desc_google_photos,
        "google cloud storage" to R.string.provider_desc_google_cloud_storage,
        "dropbox" to R.string.provider_desc_dropbox,
        "s3" to R.string.provider_desc_s3,
        "ftp" to R.string.provider_desc_ftp,
        "ftps" to R.string.provider_desc_ftps,
        "sftp" to R.string.provider_desc_sftp,
        "http" to R.string.provider_desc_http,
        "pikpak" to R.string.provider_desc_pikpak,
        "iclouddrive" to R.string.provider_desc_iclouddrive,
        "mega" to R.string.provider_desc_mega,
        "box" to R.string.provider_desc_box,
        "pcloud" to R.string.provider_desc_pcloud,
        "yandex" to R.string.provider_desc_yandex,
        "b2" to R.string.provider_desc_b2,
        "seafile" to R.string.provider_desc_seafile,
        "protondrive" to R.string.provider_desc_protondrive,
        "azureblob" to R.string.provider_desc_azureblob,
        "azurefiles" to R.string.provider_desc_azurefiles,
        "crypt" to R.string.provider_desc_crypt,
        "alias" to R.string.provider_desc_alias,
        "union" to R.string.provider_desc_union,
        "local" to R.string.provider_desc_local,
        "cache" to R.string.provider_desc_cache,
        "chunker" to R.string.provider_desc_chunker,
        "combine" to R.string.provider_desc_combine,
        "compress" to R.string.provider_desc_compress,
        "koofr" to R.string.provider_desc_koofr,
        "jottacloud" to R.string.provider_desc_jottacloud,
        "swift" to R.string.provider_desc_swift,
        "storj" to R.string.provider_desc_storj,
        "qingstor" to R.string.provider_desc_qingstor,
        "mailru" to R.string.provider_desc_mailru,
        "sharefile" to R.string.provider_desc_sharefile,
        "opendrive" to R.string.provider_desc_opendrive,
        "cloudinary" to R.string.provider_desc_cloudinary,
        "doi" to R.string.provider_desc_doi,
        "fichier" to R.string.provider_desc_fichier,
        "filefabric" to R.string.provider_desc_filefabric,
        "filelu" to R.string.provider_desc_filelu,
        "filescom" to R.string.provider_desc_filescom,
        "gofile" to R.string.provider_desc_gofile,
        "hasher" to R.string.provider_desc_hasher,
        "hdfs" to R.string.provider_desc_hdfs,
        "hidrive" to R.string.provider_desc_hidrive,
        "imagekit" to R.string.provider_desc_imagekit,
        "internetarchive" to R.string.provider_desc_internetarchive,
        "linkbox" to R.string.provider_desc_linkbox,
        "memory" to R.string.provider_desc_memory,
        "netstorage" to R.string.provider_desc_netstorage,
        "oracleobjectstorage" to R.string.provider_desc_oracleobjectstorage,
        "pixeldrain" to R.string.provider_desc_pixeldrain,
        "premiumizeme" to R.string.provider_desc_premiumizeme,
        "putio" to R.string.provider_desc_putio,
        "quatrix" to R.string.provider_desc_quatrix,
        "sia" to R.string.provider_desc_sia,
        "sugarsync" to R.string.provider_desc_sugarsync,
        "ulozto" to R.string.provider_desc_ulozto,
        "uptobox" to R.string.provider_desc_uptobox,
        "zoho" to R.string.provider_desc_zoho
    )

    private val COMMON_OPTION_RESOURCES: Map<String, LocalizedOptionResources> = mapOf(
        "client_id" to LocalizedOptionResources(
            R.string.rc_common_opt_client_id_title,
            R.string.rc_common_opt_client_id_help,
            hintRes = R.string.rc_common_opt_client_id_hint
        ),
        "client_secret" to LocalizedOptionResources(
            R.string.rc_common_opt_client_secret_title,
            R.string.rc_common_opt_client_secret_help,
            hintRes = R.string.rc_common_opt_client_secret_hint
        ),
        "token" to LocalizedOptionResources(
            R.string.rc_common_opt_token_title,
            R.string.rc_common_opt_token_help,
            hintRes = R.string.rc_common_opt_token_hint
        ),
        "auth_url" to LocalizedOptionResources(
            R.string.rc_common_opt_auth_url_title,
            R.string.rc_common_opt_auth_url_help,
            hintRes = R.string.rc_common_opt_auth_url_hint
        ),
        "token_url" to LocalizedOptionResources(
            R.string.rc_common_opt_token_url_title,
            R.string.rc_common_opt_token_url_help,
            hintRes = R.string.rc_common_opt_token_url_hint
        ),
        "client_credentials" to LocalizedOptionResources(
            R.string.rc_common_opt_client_credentials_title,
            R.string.rc_common_opt_client_credentials_help,
            checkboxLabelRes = R.string.rc_common_opt_client_credentials_checkbox
        ),
        "url" to LocalizedOptionResources(
            R.string.rc_common_opt_url_title,
            R.string.rc_common_opt_url_help,
            hintRes = R.string.rc_common_opt_url_hint
        ),
        "host" to LocalizedOptionResources(
            R.string.rc_common_opt_host_title,
            R.string.rc_common_opt_host_help,
            hintRes = R.string.rc_common_opt_host_hint
        ),
        "port" to LocalizedOptionResources(
            R.string.rc_common_opt_port_title,
            R.string.rc_common_opt_port_help,
            hintRes = R.string.rc_common_opt_port_hint
        ),
        "user" to LocalizedOptionResources(
            R.string.rc_common_opt_user_title,
            R.string.rc_common_opt_user_help,
            hintRes = R.string.rc_common_opt_user_hint
        ),
        "username" to LocalizedOptionResources(
            R.string.rc_common_opt_username_title,
            R.string.rc_common_opt_username_help,
            hintRes = R.string.rc_common_opt_username_hint
        ),
        "pass" to LocalizedOptionResources(
            R.string.rc_common_opt_pass_title,
            R.string.rc_common_opt_pass_help,
            hintRes = R.string.rc_common_opt_pass_hint
        ),
        "password" to LocalizedOptionResources(
            R.string.rc_common_opt_password_title,
            R.string.rc_common_opt_password_help,
            hintRes = R.string.rc_common_opt_password_hint
        ),
        "domain" to LocalizedOptionResources(
            R.string.rc_common_opt_domain_title,
            R.string.rc_common_opt_domain_help,
            hintRes = R.string.rc_common_opt_domain_hint
        ),
        "endpoint" to LocalizedOptionResources(
            R.string.rc_common_opt_endpoint_title,
            R.string.rc_common_opt_endpoint_help,
            hintRes = R.string.rc_common_opt_endpoint_hint
        ),
        "region" to LocalizedOptionResources(
            R.string.rc_common_opt_region_title,
            R.string.rc_common_opt_region_help,
            hintRes = R.string.rc_common_opt_region_hint
        ),
        "account" to LocalizedOptionResources(
            R.string.rc_common_opt_account_title,
            R.string.rc_common_opt_account_help,
            hintRes = R.string.rc_common_opt_account_hint
        ),
        "key" to LocalizedOptionResources(
            R.string.rc_common_opt_key_title,
            R.string.rc_common_opt_key_help,
            hintRes = R.string.rc_common_opt_key_hint
        ),
        "api_key" to LocalizedOptionResources(
            R.string.rc_common_opt_api_key_title,
            R.string.rc_common_opt_api_key_help,
            hintRes = R.string.rc_common_opt_api_key_hint
        ),
        "access_token" to LocalizedOptionResources(
            R.string.rc_common_opt_access_token_title,
            R.string.rc_common_opt_access_token_help,
            hintRes = R.string.rc_common_opt_access_token_hint
        ),
        "bearer_token" to LocalizedOptionResources(
            R.string.rc_common_opt_bearer_token_title,
            R.string.rc_common_opt_bearer_token_help,
            hintRes = R.string.rc_common_opt_bearer_token_hint
        ),
        "tenant" to LocalizedOptionResources(
            R.string.rc_common_opt_tenant_title,
            R.string.rc_common_opt_tenant_help,
            hintRes = R.string.rc_common_opt_tenant_hint
        ),
        "impersonate" to LocalizedOptionResources(
            R.string.rc_common_opt_impersonate_title,
            R.string.rc_common_opt_impersonate_help,
            hintRes = R.string.rc_common_opt_impersonate_hint
        ),
        "root_folder_id" to LocalizedOptionResources(
            R.string.rc_common_opt_root_folder_id_title,
            R.string.rc_common_opt_root_folder_id_help,
            hintRes = R.string.rc_common_opt_root_folder_id_hint
        ),
        "remote" to LocalizedOptionResources(
            R.string.rc_common_opt_remote_title,
            R.string.rc_common_opt_remote_help,
            hintRes = R.string.rc_common_opt_remote_hint
        ),
        "2fa" to LocalizedOptionResources(
            R.string.rc_common_opt_2fa_title,
            R.string.rc_common_opt_2fa_help,
            hintRes = R.string.rc_common_opt_2fa_hint,
            checkboxLabelRes = R.string.rc_common_opt_2fa_checkbox
        ),
        "headers" to LocalizedOptionResources(
            R.string.rc_common_opt_headers_title,
            R.string.rc_common_opt_headers_help,
            hintRes = R.string.rc_common_opt_headers_hint
        ),
        "user_agent" to LocalizedOptionResources(
            R.string.rc_common_opt_user_agent_title,
            R.string.rc_common_opt_user_agent_help,
            hintRes = R.string.rc_common_opt_user_agent_hint
        ),
        "proxy" to LocalizedOptionResources(
            R.string.rc_common_opt_proxy_title,
            R.string.rc_common_opt_proxy_help,
            hintRes = R.string.rc_common_opt_proxy_hint
        ),
        "socks_proxy" to LocalizedOptionResources(
            R.string.rc_common_opt_socks_proxy_title,
            R.string.rc_common_opt_socks_proxy_help,
            hintRes = R.string.rc_common_opt_socks_proxy_hint
        ),
        "unix_socket" to LocalizedOptionResources(
            R.string.rc_common_opt_unix_socket_title,
            R.string.rc_common_opt_unix_socket_help,
            hintRes = R.string.rc_common_opt_unix_socket_hint
        ),
        "no_check_certificate" to LocalizedOptionResources(
            R.string.rc_common_opt_no_check_certificate_title,
            R.string.rc_common_opt_no_check_certificate_help,
            checkboxLabelRes = R.string.rc_common_opt_no_check_certificate_checkbox
        ),
        "chunk_size" to LocalizedOptionResources(
            R.string.rc_common_opt_chunk_size_title,
            R.string.rc_common_opt_chunk_size_help
        ),
        "upload_cutoff" to LocalizedOptionResources(
            R.string.rc_common_opt_upload_cutoff_title,
            R.string.rc_common_opt_upload_cutoff_help
        ),
        "upload_concurrency" to LocalizedOptionResources(
            R.string.rc_common_opt_upload_concurrency_title,
            R.string.rc_common_opt_upload_concurrency_help,
            hintRes = R.string.rc_common_opt_upload_concurrency_hint
        ),
        "copy_cutoff" to LocalizedOptionResources(
            R.string.rc_common_opt_copy_cutoff_title,
            R.string.rc_common_opt_copy_cutoff_help
        ),
        "copy_concurrency" to LocalizedOptionResources(
            R.string.rc_common_opt_copy_concurrency_title,
            R.string.rc_common_opt_copy_concurrency_help,
            hintRes = R.string.rc_common_opt_copy_concurrency_hint
        ),
        "list_chunk" to LocalizedOptionResources(
            R.string.rc_common_opt_list_chunk_title,
            R.string.rc_common_opt_list_chunk_help,
            hintRes = R.string.rc_common_opt_list_chunk_hint
        ),
        "pacer_min_sleep" to LocalizedOptionResources(
            R.string.rc_common_opt_pacer_min_sleep_title,
            R.string.rc_common_opt_pacer_min_sleep_help,
            hintRes = R.string.rc_common_opt_pacer_min_sleep_hint
        ),
        "idle_timeout" to LocalizedOptionResources(
            R.string.rc_common_opt_idle_timeout_title,
            R.string.rc_common_opt_idle_timeout_help,
            hintRes = R.string.rc_common_opt_idle_timeout_hint
        ),
        "timeout" to LocalizedOptionResources(
            R.string.rc_common_opt_timeout_title,
            R.string.rc_common_opt_timeout_help,
            hintRes = R.string.rc_common_opt_timeout_hint
        ),
        "encoding" to LocalizedOptionResources(
            R.string.rc_common_opt_encoding_title,
            R.string.rc_common_opt_encoding_help,
            hintRes = R.string.rc_common_opt_encoding_hint
        ),
        "hashes" to LocalizedOptionResources(
            R.string.rc_common_opt_hashes_title,
            R.string.rc_common_opt_hashes_help,
            hintRes = R.string.rc_common_opt_hashes_hint
        ),
        "hard_delete" to LocalizedOptionResources(
            R.string.rc_common_opt_hard_delete_title,
            R.string.rc_common_opt_hard_delete_help,
            checkboxLabelRes = R.string.rc_common_opt_hard_delete_checkbox
        ),
        "use_trash" to LocalizedOptionResources(
            R.string.rc_common_opt_use_trash_title,
            R.string.rc_common_opt_use_trash_help,
            checkboxLabelRes = R.string.rc_common_opt_use_trash_checkbox
        ),
        "trashed_only" to LocalizedOptionResources(
            R.string.rc_common_opt_trashed_only_title,
            R.string.rc_common_opt_trashed_only_help,
            checkboxLabelRes = R.string.rc_common_opt_trashed_only_checkbox
        ),
        "read_only" to LocalizedOptionResources(
            R.string.rc_common_opt_read_only_title,
            R.string.rc_common_opt_read_only_help,
            checkboxLabelRes = R.string.rc_common_opt_read_only_checkbox
        ),
        "disable_checksum" to LocalizedOptionResources(
            R.string.rc_common_opt_disable_checksum_title,
            R.string.rc_common_opt_disable_checksum_help,
            checkboxLabelRes = R.string.rc_common_opt_disable_checksum_checkbox
        ),
        "server_side_across_configs" to LocalizedOptionResources(
            R.string.rc_common_opt_server_side_across_configs_title,
            R.string.rc_common_opt_server_side_across_configs_help,
            checkboxLabelRes = R.string.rc_common_opt_server_side_across_configs_checkbox
        ),
        "description" to LocalizedOptionResources(
            R.string.rc_common_opt_description_title,
            R.string.rc_common_opt_description_help,
            hintRes = R.string.rc_common_opt_description_hint
        )
    )

    private val WEBDAV_VENDOR_LABELS = mapOf(
        "fastmail" to R.string.webdav_vendor_fastmail,
        "nextcloud" to R.string.webdav_vendor_nextcloud,
        "owncloud" to R.string.webdav_vendor_owncloud,
        "infinitescale" to R.string.webdav_vendor_infinitescale,
        "sharepoint" to R.string.webdav_vendor_sharepoint,
        "sharepoint-ntlm" to R.string.webdav_vendor_sharepoint_ntlm,
        "rclone" to R.string.webdav_vendor_rclone,
        "other" to R.string.webdav_vendor_other
    )

    private val WEBDAV_OPTIONS = mapOf(
        "url" to LocalizedOptionResources(R.string.webdav_opt_url_title, R.string.webdav_opt_url_help, hintRes = R.string.webdav_opt_url_hint),
        "vendor" to LocalizedOptionResources(R.string.webdav_opt_vendor_title, R.string.webdav_opt_vendor_help, hintRes = R.string.webdav_opt_vendor_hint, exampleLabelRes = WEBDAV_VENDOR_LABELS),
        "user" to LocalizedOptionResources(R.string.webdav_opt_user_title, R.string.webdav_opt_user_help, hintRes = R.string.webdav_opt_user_hint),
        "pass" to LocalizedOptionResources(R.string.webdav_opt_pass_title, R.string.webdav_opt_pass_help, hintRes = R.string.webdav_opt_pass_hint),
        "bearer_token" to LocalizedOptionResources(R.string.webdav_opt_bearer_token_title, R.string.webdav_opt_bearer_token_help, hintRes = R.string.webdav_opt_bearer_token_hint),
        "bearer_token_command" to LocalizedOptionResources(R.string.webdav_opt_bearer_token_command_title, R.string.webdav_opt_bearer_token_command_help, hintRes = R.string.webdav_opt_bearer_token_command_hint),
        "encoding" to LocalizedOptionResources(R.string.webdav_opt_encoding_title, R.string.webdav_opt_encoding_help, hintRes = R.string.webdav_opt_encoding_hint),
        "headers" to LocalizedOptionResources(R.string.webdav_opt_headers_title, R.string.webdav_opt_headers_help, hintRes = R.string.webdav_opt_headers_hint),
        "pacer_min_sleep" to LocalizedOptionResources(R.string.webdav_opt_pacer_min_sleep_title, R.string.webdav_opt_pacer_min_sleep_help, hintRes = R.string.webdav_opt_pacer_min_sleep_hint),
        "nextcloud_chunk_size" to LocalizedOptionResources(R.string.webdav_opt_nextcloud_chunk_size_title, R.string.webdav_opt_nextcloud_chunk_size_help),
        "owncloud_exclude_shares" to LocalizedOptionResources(R.string.webdav_opt_owncloud_exclude_shares_title, R.string.webdav_opt_owncloud_exclude_shares_help, checkboxLabelRes = R.string.webdav_opt_owncloud_exclude_shares_checkbox),
        "owncloud_exclude_mounts" to LocalizedOptionResources(R.string.webdav_opt_owncloud_exclude_mounts_title, R.string.webdav_opt_owncloud_exclude_mounts_help, checkboxLabelRes = R.string.webdav_opt_owncloud_exclude_mounts_checkbox),
        "unix_socket" to LocalizedOptionResources(R.string.webdav_opt_unix_socket_title, R.string.webdav_opt_unix_socket_help, hintRes = R.string.webdav_opt_unix_socket_hint),
        "auth_redirect" to LocalizedOptionResources(R.string.webdav_opt_auth_redirect_title, R.string.webdav_opt_auth_redirect_help, checkboxLabelRes = R.string.webdav_opt_auth_redirect_checkbox),
        "description" to LocalizedOptionResources(R.string.webdav_opt_description_title, R.string.webdav_opt_description_help, hintRes = R.string.webdav_opt_description_hint)
    )

    private val OPENLIST_OPTIONS = mapOf(
        "url" to LocalizedOptionResources(R.string.openlist_opt_url_title, R.string.openlist_opt_url_help, hintRes = R.string.openlist_opt_url_hint),
        "user" to LocalizedOptionResources(R.string.openlist_opt_user_title, R.string.openlist_opt_user_help, hintRes = R.string.openlist_opt_user_hint),
        "pass" to LocalizedOptionResources(R.string.openlist_opt_pass_title, R.string.openlist_opt_pass_help, hintRes = R.string.openlist_opt_pass_hint),
        "token" to LocalizedOptionResources(R.string.openlist_opt_token_title, R.string.openlist_opt_token_help, hintRes = R.string.openlist_opt_token_hint),
        "otp_code" to LocalizedOptionResources(R.string.openlist_opt_otp_code_title, R.string.openlist_opt_otp_code_help, hintRes = R.string.openlist_opt_otp_code_hint),
        "folder_password" to LocalizedOptionResources(R.string.openlist_opt_folder_password_title, R.string.openlist_opt_folder_password_help, hintRes = R.string.openlist_opt_folder_password_hint),
        "use_proxy" to LocalizedOptionResources(R.string.openlist_opt_use_proxy_title, R.string.openlist_opt_use_proxy_help, checkboxLabelRes = R.string.openlist_opt_use_proxy_checkbox),
        "as_task" to LocalizedOptionResources(R.string.openlist_opt_as_task_title, R.string.openlist_opt_as_task_help, checkboxLabelRes = R.string.openlist_opt_as_task_checkbox),
        "refresh" to LocalizedOptionResources(R.string.openlist_opt_refresh_title, R.string.openlist_opt_refresh_help, checkboxLabelRes = R.string.openlist_opt_refresh_checkbox),
        "list_page_size" to LocalizedOptionResources(R.string.openlist_opt_list_page_size_title, R.string.openlist_opt_list_page_size_help, hintRes = R.string.openlist_opt_list_page_size_hint),
        "pacer_min_sleep" to LocalizedOptionResources(R.string.openlist_opt_pacer_min_sleep_title, R.string.openlist_opt_pacer_min_sleep_help, hintRes = R.string.openlist_opt_pacer_min_sleep_hint),
        "encoding" to LocalizedOptionResources(R.string.openlist_opt_encoding_title, R.string.openlist_opt_encoding_help, hintRes = R.string.openlist_opt_encoding_hint)
    )

    private val ONEDRIVE_REGION_LABELS = mapOf(
        "global" to R.string.rc_onedrive_region_global,
        "us" to R.string.rc_onedrive_region_us,
        "de" to R.string.rc_onedrive_region_de,
        "cn" to R.string.rc_onedrive_region_cn
    )

    private val ONEDRIVE_OPTIONS = mapOf(
        "region" to LocalizedOptionResources(R.string.rc_onedrive_opt_region_title, R.string.rc_onedrive_opt_region_help, hintRes = R.string.rc_onedrive_opt_region_hint, exampleLabelRes = ONEDRIVE_REGION_LABELS),
        "drive_id" to LocalizedOptionResources(R.string.rc_onedrive_opt_drive_id_title, R.string.rc_onedrive_opt_drive_id_help, hintRes = R.string.rc_onedrive_opt_drive_id_hint),
        "drive_type" to LocalizedOptionResources(R.string.rc_onedrive_opt_drive_type_title, R.string.rc_onedrive_opt_drive_type_help, hintRes = R.string.rc_onedrive_opt_drive_type_hint),
        "link_scope" to LocalizedOptionResources(R.string.rc_onedrive_opt_link_scope_title, R.string.rc_onedrive_opt_link_scope_help, hintRes = R.string.rc_onedrive_opt_link_scope_hint),
        "link_type" to LocalizedOptionResources(R.string.rc_onedrive_opt_link_type_title, R.string.rc_onedrive_opt_link_type_help, hintRes = R.string.rc_onedrive_opt_link_type_hint),
        "link_password" to LocalizedOptionResources(R.string.rc_onedrive_opt_link_password_title, R.string.rc_onedrive_opt_link_password_help, hintRes = R.string.rc_onedrive_opt_link_password_hint),
        "hash_type" to LocalizedOptionResources(R.string.rc_onedrive_opt_hash_type_title, R.string.rc_onedrive_opt_hash_type_help, hintRes = R.string.rc_onedrive_opt_hash_type_hint),
        "delta" to LocalizedOptionResources(R.string.rc_onedrive_opt_delta_title, R.string.rc_onedrive_opt_delta_help, checkboxLabelRes = R.string.rc_onedrive_opt_delta_checkbox),
        "expose_onenote_files" to LocalizedOptionResources(R.string.rc_onedrive_opt_expose_onenote_files_title, R.string.rc_onedrive_opt_expose_onenote_files_help, checkboxLabelRes = R.string.rc_onedrive_opt_expose_onenote_files_checkbox),
        "no_versions" to LocalizedOptionResources(R.string.rc_onedrive_opt_no_versions_title, R.string.rc_onedrive_opt_no_versions_help, checkboxLabelRes = R.string.rc_onedrive_opt_no_versions_checkbox),
        "access_scopes" to LocalizedOptionResources(R.string.rc_onedrive_opt_access_scopes_title, R.string.rc_onedrive_opt_access_scopes_help, hintRes = R.string.rc_onedrive_opt_access_scopes_hint),
        "av_override" to LocalizedOptionResources(R.string.rc_onedrive_opt_av_override_title, R.string.rc_onedrive_opt_av_override_help, checkboxLabelRes = R.string.rc_onedrive_opt_av_override_checkbox)
    )

    private val DRIVE_SCOPE_LABELS = mapOf(
        "drive" to R.string.rc_drive_scope_drive,
        "drive.readonly" to R.string.rc_drive_scope_readonly,
        "drive.file" to R.string.rc_drive_scope_file,
        "drive.appfolder" to R.string.rc_drive_scope_appfolder,
        "drive.metadata.readonly" to R.string.rc_drive_scope_metadata
    )

    private val DRIVE_OPTIONS = mapOf(
        "scope" to LocalizedOptionResources(R.string.rc_drive_opt_scope_title, R.string.rc_drive_opt_scope_help, hintRes = R.string.rc_drive_opt_scope_hint, exampleLabelRes = DRIVE_SCOPE_LABELS),
        "service_account_file" to LocalizedOptionResources(R.string.rc_drive_opt_service_account_file_title, R.string.rc_drive_opt_service_account_file_help, hintRes = R.string.rc_drive_opt_service_account_file_hint),
        "service_account_credentials" to LocalizedOptionResources(R.string.rc_drive_opt_service_account_credentials_title, R.string.rc_drive_opt_service_account_credentials_help, hintRes = R.string.rc_drive_opt_service_account_credentials_hint),
        "team_drive" to LocalizedOptionResources(R.string.rc_drive_opt_team_drive_title, R.string.rc_drive_opt_team_drive_help, hintRes = R.string.rc_drive_opt_team_drive_hint),
        "shared_with_me" to LocalizedOptionResources(R.string.rc_drive_opt_shared_with_me_title, R.string.rc_drive_opt_shared_with_me_help, checkboxLabelRes = R.string.rc_drive_opt_shared_with_me_checkbox),
        "starred_only" to LocalizedOptionResources(R.string.rc_drive_opt_starred_only_title, R.string.rc_drive_opt_starred_only_help, checkboxLabelRes = R.string.rc_drive_opt_starred_only_checkbox),
        "skip_gdocs" to LocalizedOptionResources(R.string.rc_drive_opt_skip_gdocs_title, R.string.rc_drive_opt_skip_gdocs_help, checkboxLabelRes = R.string.rc_drive_opt_skip_gdocs_checkbox),
        "show_all_gdocs" to LocalizedOptionResources(R.string.rc_drive_opt_show_all_gdocs_title, R.string.rc_drive_opt_show_all_gdocs_help, checkboxLabelRes = R.string.rc_drive_opt_show_all_gdocs_checkbox),
        "copy_shortcut_content" to LocalizedOptionResources(R.string.rc_drive_opt_copy_shortcut_content_title, R.string.rc_drive_opt_copy_shortcut_content_help, checkboxLabelRes = R.string.rc_drive_opt_copy_shortcut_content_checkbox),
        "export_formats" to LocalizedOptionResources(R.string.rc_drive_opt_export_formats_title, R.string.rc_drive_opt_export_formats_help, hintRes = R.string.rc_drive_opt_export_formats_hint),
        "import_formats" to LocalizedOptionResources(R.string.rc_drive_opt_import_formats_title, R.string.rc_drive_opt_import_formats_help, hintRes = R.string.rc_drive_opt_import_formats_hint),
        "auth_owner_only" to LocalizedOptionResources(R.string.rc_drive_opt_auth_owner_only_title, R.string.rc_drive_opt_auth_owner_only_help, checkboxLabelRes = R.string.rc_drive_opt_auth_owner_only_checkbox),
        "use_created_date" to LocalizedOptionResources(R.string.rc_drive_opt_use_created_date_title, R.string.rc_drive_opt_use_created_date_help, checkboxLabelRes = R.string.rc_drive_opt_use_created_date_checkbox)
    )

    private val GOOGLE_PHOTOS_OPTIONS = mapOf(
        "read_size" to LocalizedOptionResources(R.string.rc_gphotos_opt_read_size_title, R.string.rc_gphotos_opt_read_size_help, checkboxLabelRes = R.string.rc_gphotos_opt_read_size_checkbox),
        "start_year" to LocalizedOptionResources(R.string.rc_gphotos_opt_start_year_title, R.string.rc_gphotos_opt_start_year_help, hintRes = R.string.rc_gphotos_opt_start_year_hint),
        "include_archived" to LocalizedOptionResources(R.string.rc_gphotos_opt_include_archived_title, R.string.rc_gphotos_opt_include_archived_help, checkboxLabelRes = R.string.rc_gphotos_opt_include_archived_checkbox)
    )

    private val DROPBOX_OPTIONS = mapOf(
        "shared_files" to LocalizedOptionResources(R.string.rc_dropbox_opt_shared_files_title, R.string.rc_dropbox_opt_shared_files_help, checkboxLabelRes = R.string.rc_dropbox_opt_shared_files_checkbox),
        "shared_folders" to LocalizedOptionResources(R.string.rc_dropbox_opt_shared_folders_title, R.string.rc_dropbox_opt_shared_folders_help, checkboxLabelRes = R.string.rc_dropbox_opt_shared_folders_checkbox),
        "root_namespace" to LocalizedOptionResources(R.string.rc_dropbox_opt_root_namespace_title, R.string.rc_dropbox_opt_root_namespace_help, hintRes = R.string.rc_dropbox_opt_root_namespace_hint),
        "skip_exports" to LocalizedOptionResources(R.string.rc_dropbox_opt_skip_exports_title, R.string.rc_dropbox_opt_skip_exports_help, checkboxLabelRes = R.string.rc_dropbox_opt_skip_exports_checkbox),
        "show_all_exports" to LocalizedOptionResources(R.string.rc_dropbox_opt_show_all_exports_title, R.string.rc_dropbox_opt_show_all_exports_help, checkboxLabelRes = R.string.rc_dropbox_opt_show_all_exports_checkbox)
    )

    private val S3_PROVIDER_LABELS = mapOf(
        "AWS" to R.string.rc_s3_provider_aws,
        "Alibaba" to R.string.rc_s3_provider_alibaba,
        "TencentCOS" to R.string.rc_s3_provider_tencentcos,
        "Cloudflare" to R.string.rc_s3_provider_cloudflare,
        "Minio" to R.string.rc_s3_provider_minio,
        "Ceph" to R.string.rc_s3_provider_ceph,
        "DigitalOcean" to R.string.rc_s3_provider_digitalocean,
        "GCS" to R.string.rc_s3_provider_gcs,
        "HuaweiOBS" to R.string.rc_s3_provider_huaweiobs,
        "IBMCOS" to R.string.rc_s3_provider_ibmcos,
        "IDrive" to R.string.rc_s3_provider_idrive,
        "ChinaMobile" to R.string.rc_s3_provider_chinamobile,
        "Netease" to R.string.rc_s3_provider_netease,
        "OVHcloud" to R.string.rc_s3_provider_ovhcloud,
        "Rclone" to R.string.rc_s3_provider_rclone,
        "Scaleway" to R.string.rc_s3_provider_scaleway,
        "SeaweedFS" to R.string.rc_s3_provider_seaweedfs,
        "Storj" to R.string.rc_s3_provider_storj,
        "Synology" to R.string.rc_s3_provider_synology,
        "Wasabi" to R.string.rc_s3_provider_wasabi,
        "Qiniu" to R.string.rc_s3_provider_qiniu,
        "Other" to R.string.rc_s3_provider_other
    )

    private val S3_OPTIONS = mapOf(
        "provider" to LocalizedOptionResources(R.string.rc_s3_opt_provider_title, R.string.rc_s3_opt_provider_help, hintRes = R.string.rc_s3_opt_provider_hint, exampleLabelRes = S3_PROVIDER_LABELS),
        "env_auth" to LocalizedOptionResources(R.string.rc_s3_opt_env_auth_title, R.string.rc_s3_opt_env_auth_help, checkboxLabelRes = R.string.rc_s3_opt_env_auth_checkbox),
        "access_key_id" to LocalizedOptionResources(R.string.rc_s3_opt_access_key_id_title, R.string.rc_s3_opt_access_key_id_help, hintRes = R.string.rc_s3_opt_access_key_id_hint),
        "secret_access_key" to LocalizedOptionResources(R.string.rc_s3_opt_secret_access_key_title, R.string.rc_s3_opt_secret_access_key_help, hintRes = R.string.rc_s3_opt_secret_access_key_hint),
        "location_constraint" to LocalizedOptionResources(R.string.rc_s3_opt_location_constraint_title, R.string.rc_s3_opt_location_constraint_help, hintRes = R.string.rc_s3_opt_location_constraint_hint),
        "acl" to LocalizedOptionResources(R.string.rc_s3_opt_acl_title, R.string.rc_s3_opt_acl_help, hintRes = R.string.rc_s3_opt_acl_hint),
        "bucket_acl" to LocalizedOptionResources(R.string.rc_s3_opt_bucket_acl_title, R.string.rc_s3_opt_bucket_acl_help, hintRes = R.string.rc_s3_opt_bucket_acl_hint),
        "server_side_encryption" to LocalizedOptionResources(R.string.rc_s3_opt_sse_title, R.string.rc_s3_opt_sse_help, hintRes = R.string.rc_s3_opt_sse_hint),
        "sse_kms_key_id" to LocalizedOptionResources(R.string.rc_s3_opt_sse_kms_key_id_title, R.string.rc_s3_opt_sse_kms_key_id_help, hintRes = R.string.rc_s3_opt_sse_kms_key_id_hint),
        "storage_class" to LocalizedOptionResources(R.string.rc_s3_opt_storage_class_title, R.string.rc_s3_opt_storage_class_help, hintRes = R.string.rc_s3_opt_storage_class_hint),
        "session_token" to LocalizedOptionResources(R.string.rc_s3_opt_session_token_title, R.string.rc_s3_opt_session_token_help, hintRes = R.string.rc_s3_opt_session_token_hint),
        "force_path_style" to LocalizedOptionResources(R.string.rc_s3_opt_force_path_style_title, R.string.rc_s3_opt_force_path_style_help, checkboxLabelRes = R.string.rc_s3_opt_force_path_style_checkbox),
        "v2_auth" to LocalizedOptionResources(R.string.rc_s3_opt_v2_auth_title, R.string.rc_s3_opt_v2_auth_help, checkboxLabelRes = R.string.rc_s3_opt_v2_auth_checkbox),
        "no_check_bucket" to LocalizedOptionResources(R.string.rc_s3_opt_no_check_bucket_title, R.string.rc_s3_opt_no_check_bucket_help, checkboxLabelRes = R.string.rc_s3_opt_no_check_bucket_checkbox),
        "profile" to LocalizedOptionResources(R.string.rc_s3_opt_profile_title, R.string.rc_s3_opt_profile_help, hintRes = R.string.rc_s3_opt_profile_hint),
        "shared_credentials_file" to LocalizedOptionResources(R.string.rc_s3_opt_shared_credentials_file_title, R.string.rc_s3_opt_shared_credentials_file_help, hintRes = R.string.rc_s3_opt_shared_credentials_file_hint),
        "requester_pays" to LocalizedOptionResources(R.string.rc_s3_opt_requester_pays_title, R.string.rc_s3_opt_requester_pays_help, checkboxLabelRes = R.string.rc_s3_opt_requester_pays_checkbox)
    )

    private val FTP_OPTIONS = mapOf(
        "tls" to LocalizedOptionResources(R.string.rc_ftp_opt_tls_title, R.string.rc_ftp_opt_tls_help, checkboxLabelRes = R.string.rc_ftp_opt_tls_checkbox),
        "explicit_tls" to LocalizedOptionResources(R.string.rc_ftp_opt_explicit_tls_title, R.string.rc_ftp_opt_explicit_tls_help, checkboxLabelRes = R.string.rc_ftp_opt_explicit_tls_checkbox),
        "concurrency" to LocalizedOptionResources(R.string.rc_ftp_opt_concurrency_title, R.string.rc_ftp_opt_concurrency_help, hintRes = R.string.rc_ftp_opt_concurrency_hint),
        "disable_epsv" to LocalizedOptionResources(R.string.rc_ftp_opt_disable_epsv_title, R.string.rc_ftp_opt_disable_epsv_help, checkboxLabelRes = R.string.rc_ftp_opt_disable_epsv_checkbox),
        "disable_mlsd" to LocalizedOptionResources(R.string.rc_ftp_opt_disable_mlsd_title, R.string.rc_ftp_opt_disable_mlsd_help, checkboxLabelRes = R.string.rc_ftp_opt_disable_mlsd_checkbox),
        "disable_utf8" to LocalizedOptionResources(R.string.rc_ftp_opt_disable_utf8_title, R.string.rc_ftp_opt_disable_utf8_help, checkboxLabelRes = R.string.rc_ftp_opt_disable_utf8_checkbox),
        "writing_mdtm" to LocalizedOptionResources(R.string.rc_ftp_opt_writing_mdtm_title, R.string.rc_ftp_opt_writing_mdtm_help, checkboxLabelRes = R.string.rc_ftp_opt_writing_mdtm_checkbox),
        "force_list_hidden" to LocalizedOptionResources(R.string.rc_ftp_opt_force_list_hidden_title, R.string.rc_ftp_opt_force_list_hidden_help, checkboxLabelRes = R.string.rc_ftp_opt_force_list_hidden_checkbox),
        "close_timeout" to LocalizedOptionResources(R.string.rc_ftp_opt_close_timeout_title, R.string.rc_ftp_opt_close_timeout_help, hintRes = R.string.rc_ftp_opt_close_timeout_hint),
        "ask_password" to LocalizedOptionResources(R.string.rc_ftp_opt_ask_password_title, R.string.rc_ftp_opt_ask_password_help, checkboxLabelRes = R.string.rc_ftp_opt_ask_password_checkbox)
    )

    private val SFTP_OPTIONS = mapOf(
        "key_pem" to LocalizedOptionResources(R.string.rc_sftp_opt_key_pem_title, R.string.rc_sftp_opt_key_pem_help, hintRes = R.string.rc_sftp_opt_key_pem_hint),
        "key_file" to LocalizedOptionResources(R.string.rc_sftp_opt_key_file_title, R.string.rc_sftp_opt_key_file_help, hintRes = R.string.rc_sftp_opt_key_file_hint),
        "key_file_pass" to LocalizedOptionResources(R.string.rc_sftp_opt_key_file_pass_title, R.string.rc_sftp_opt_key_file_pass_help, hintRes = R.string.rc_sftp_opt_key_file_pass_hint),
        "pubkey" to LocalizedOptionResources(R.string.rc_sftp_opt_pubkey_title, R.string.rc_sftp_opt_pubkey_help, hintRes = R.string.rc_sftp_opt_pubkey_hint),
        "pubkey_file" to LocalizedOptionResources(R.string.rc_sftp_opt_pubkey_file_title, R.string.rc_sftp_opt_pubkey_file_help, hintRes = R.string.rc_sftp_opt_pubkey_file_hint),
        "key_use_agent" to LocalizedOptionResources(R.string.rc_sftp_opt_key_use_agent_title, R.string.rc_sftp_opt_key_use_agent_help, checkboxLabelRes = R.string.rc_sftp_opt_key_use_agent_checkbox),
        "use_insecure_cipher" to LocalizedOptionResources(R.string.rc_sftp_opt_use_insecure_cipher_title, R.string.rc_sftp_opt_use_insecure_cipher_help, checkboxLabelRes = R.string.rc_sftp_opt_use_insecure_cipher_checkbox),
        "disable_hashcheck" to LocalizedOptionResources(R.string.rc_sftp_opt_disable_hashcheck_title, R.string.rc_sftp_opt_disable_hashcheck_help, checkboxLabelRes = R.string.rc_sftp_opt_disable_hashcheck_checkbox),
        "path_override" to LocalizedOptionResources(R.string.rc_sftp_opt_path_override_title, R.string.rc_sftp_opt_path_override_help, hintRes = R.string.rc_sftp_opt_path_override_hint),
        "known_hosts_file" to LocalizedOptionResources(R.string.rc_sftp_opt_known_hosts_file_title, R.string.rc_sftp_opt_known_hosts_file_help, hintRes = R.string.rc_sftp_opt_known_hosts_file_hint),
        "set_modtime" to LocalizedOptionResources(R.string.rc_sftp_opt_set_modtime_title, R.string.rc_sftp_opt_set_modtime_help, checkboxLabelRes = R.string.rc_sftp_opt_set_modtime_checkbox),
        "shell_type" to LocalizedOptionResources(R.string.rc_sftp_opt_shell_type_title, R.string.rc_sftp_opt_shell_type_help, hintRes = R.string.rc_sftp_opt_shell_type_hint),
        "skip_links" to LocalizedOptionResources(R.string.rc_sftp_opt_skip_links_title, R.string.rc_sftp_opt_skip_links_help, checkboxLabelRes = R.string.rc_sftp_opt_skip_links_checkbox)
    )

    private val HTTP_OPTIONS = mapOf(
        "no_head" to LocalizedOptionResources(R.string.rc_http_opt_no_head_title, R.string.rc_http_opt_no_head_help, checkboxLabelRes = R.string.rc_http_opt_no_head_checkbox),
        "no_escape" to LocalizedOptionResources(R.string.rc_http_opt_no_escape_title, R.string.rc_http_opt_no_escape_help, checkboxLabelRes = R.string.rc_http_opt_no_escape_checkbox),
        "no_slash" to LocalizedOptionResources(R.string.rc_http_opt_no_slash_title, R.string.rc_http_opt_no_slash_help, checkboxLabelRes = R.string.rc_http_opt_no_slash_checkbox)
    )

    private val PIKPAK_OPTIONS = mapOf(
        "device_id" to LocalizedOptionResources(R.string.rc_pikpak_opt_device_id_title, R.string.rc_pikpak_opt_device_id_help, hintRes = R.string.rc_pikpak_opt_device_id_hint),
        "no_media_link" to LocalizedOptionResources(R.string.rc_pikpak_opt_no_media_link_title, R.string.rc_pikpak_opt_no_media_link_help, checkboxLabelRes = R.string.rc_pikpak_opt_no_media_link_checkbox),
        "hash_memory_limit" to LocalizedOptionResources(R.string.rc_pikpak_opt_hash_memory_limit_title, R.string.rc_pikpak_opt_hash_memory_limit_help)
    )

    private val ICLOUD_OPTIONS = mapOf(
        "apple_id" to LocalizedOptionResources(R.string.rc_iclouddrive_opt_apple_id_title, R.string.rc_iclouddrive_opt_apple_id_help, hintRes = R.string.rc_iclouddrive_opt_apple_id_hint)
    )

    private val MEGA_OPTIONS = mapOf(
        "debug" to LocalizedOptionResources(R.string.rc_mega_opt_debug_title, R.string.rc_mega_opt_debug_help, checkboxLabelRes = R.string.rc_mega_opt_debug_checkbox),
        "use_https" to LocalizedOptionResources(R.string.rc_mega_opt_use_https_title, R.string.rc_mega_opt_use_https_help, checkboxLabelRes = R.string.rc_mega_opt_use_https_checkbox)
    )

    private val BOX_OPTIONS = mapOf(
        "box_config_file" to LocalizedOptionResources(R.string.rc_box_opt_box_config_file_title, R.string.rc_box_opt_box_config_file_help, hintRes = R.string.rc_box_opt_box_config_file_hint),
        "box_sub_type" to LocalizedOptionResources(R.string.rc_box_opt_box_sub_type_title, R.string.rc_box_opt_box_sub_type_help, hintRes = R.string.rc_box_opt_box_sub_type_hint),
        "owned_by" to LocalizedOptionResources(R.string.rc_box_opt_owned_by_title, R.string.rc_box_opt_owned_by_help, hintRes = R.string.rc_box_opt_owned_by_hint),
        "commit_retries" to LocalizedOptionResources(R.string.rc_box_opt_commit_retries_title, R.string.rc_box_opt_commit_retries_help, hintRes = R.string.rc_box_opt_commit_retries_hint)
    )

    private val PCLOUD_HOSTNAME_LABELS = mapOf(
        "api.pcloud.com" to R.string.rc_pcloud_host_us,
        "eapi.pcloud.com" to R.string.rc_pcloud_host_eu
    )

    private val PCLOUD_OPTIONS = mapOf(
        "hostname" to LocalizedOptionResources(R.string.rc_pcloud_opt_hostname_title, R.string.rc_pcloud_opt_hostname_help, hintRes = R.string.rc_pcloud_opt_hostname_hint, exampleLabelRes = PCLOUD_HOSTNAME_LABELS)
    )

    private val YANDEX_OPTIONS = mapOf(
        "spoof_ua" to LocalizedOptionResources(R.string.rc_yandex_opt_spoof_ua_title, R.string.rc_yandex_opt_spoof_ua_help, checkboxLabelRes = R.string.rc_yandex_opt_spoof_ua_checkbox)
    )

    private val B2_OPTIONS = mapOf(
        "download_url" to LocalizedOptionResources(R.string.rc_b2_opt_download_url_title, R.string.rc_b2_opt_download_url_help, hintRes = R.string.rc_b2_opt_download_url_hint),
        "versions" to LocalizedOptionResources(R.string.rc_b2_opt_versions_title, R.string.rc_b2_opt_versions_help, checkboxLabelRes = R.string.rc_b2_opt_versions_checkbox),
        "version_at" to LocalizedOptionResources(R.string.rc_b2_opt_version_at_title, R.string.rc_b2_opt_version_at_help, hintRes = R.string.rc_b2_opt_version_at_hint),
        "download_auth_duration" to LocalizedOptionResources(R.string.rc_b2_opt_download_auth_duration_title, R.string.rc_b2_opt_download_auth_duration_help, hintRes = R.string.rc_b2_opt_download_auth_duration_hint)
    )

    private val SEAFILE_OPTIONS = mapOf(
        "library" to LocalizedOptionResources(R.string.rc_seafile_opt_library_title, R.string.rc_seafile_opt_library_help, hintRes = R.string.rc_seafile_opt_library_hint),
        "library_key" to LocalizedOptionResources(R.string.rc_seafile_opt_library_key_title, R.string.rc_seafile_opt_library_key_help, hintRes = R.string.rc_seafile_opt_library_key_hint),
        "create_library" to LocalizedOptionResources(R.string.rc_seafile_opt_create_library_title, R.string.rc_seafile_opt_create_library_help, checkboxLabelRes = R.string.rc_seafile_opt_create_library_checkbox)
    )

    private val PROTON_OPTIONS = mapOf(
        "mailbox_password" to LocalizedOptionResources(R.string.rc_proton_opt_mailbox_password_title, R.string.rc_proton_opt_mailbox_password_help, hintRes = R.string.rc_proton_opt_mailbox_password_hint),
        "replace_existing_draft" to LocalizedOptionResources(R.string.rc_proton_opt_replace_existing_draft_title, R.string.rc_proton_opt_replace_existing_draft_help, checkboxLabelRes = R.string.rc_proton_opt_replace_existing_draft_checkbox),
        "enable_caching" to LocalizedOptionResources(R.string.rc_proton_opt_enable_caching_title, R.string.rc_proton_opt_enable_caching_help, checkboxLabelRes = R.string.rc_proton_opt_enable_caching_checkbox),
        "original_file_size" to LocalizedOptionResources(R.string.rc_proton_opt_original_file_size_title, R.string.rc_proton_opt_original_file_size_help, checkboxLabelRes = R.string.rc_proton_opt_original_file_size_checkbox),
        "app_version" to LocalizedOptionResources(R.string.rc_proton_opt_app_version_title, R.string.rc_proton_opt_app_version_help, hintRes = R.string.rc_proton_opt_app_version_hint)
    )

    private val AZURE_OPTIONS = mapOf(
        "sas_url" to LocalizedOptionResources(R.string.rc_azure_opt_sas_url_title, R.string.rc_azure_opt_sas_url_help, hintRes = R.string.rc_azure_opt_sas_url_hint),
        "service_principal_file" to LocalizedOptionResources(R.string.rc_azure_opt_service_principal_file_title, R.string.rc_azure_opt_service_principal_file_help, hintRes = R.string.rc_azure_opt_service_principal_file_hint),
        "use_msi" to LocalizedOptionResources(R.string.rc_azure_opt_use_msi_title, R.string.rc_azure_opt_use_msi_help, checkboxLabelRes = R.string.rc_azure_opt_use_msi_checkbox),
        "use_emulator" to LocalizedOptionResources(R.string.rc_azure_opt_use_emulator_title, R.string.rc_azure_opt_use_emulator_help, checkboxLabelRes = R.string.rc_azure_opt_use_emulator_checkbox),
        "access_tier" to LocalizedOptionResources(R.string.rc_azure_opt_access_tier_title, R.string.rc_azure_opt_access_tier_help, hintRes = R.string.rc_azure_opt_access_tier_hint),
        "public_access" to LocalizedOptionResources(R.string.rc_azure_opt_public_access_title, R.string.rc_azure_opt_public_access_help, hintRes = R.string.rc_azure_opt_public_access_hint)
    )

    private val CRYPT_FILENAME_ENCRYPTION_LABELS = mapOf(
        "standard" to R.string.rc_crypt_fn_standard,
        "obfuscate" to R.string.rc_crypt_fn_obfuscate,
        "off" to R.string.rc_crypt_fn_off
    )

    private val CRYPT_OPTIONS = mapOf(
        "filename_encryption" to LocalizedOptionResources(R.string.rc_crypt_opt_filename_encryption_title, R.string.rc_crypt_opt_filename_encryption_help, hintRes = R.string.rc_crypt_opt_filename_encryption_hint, exampleLabelRes = CRYPT_FILENAME_ENCRYPTION_LABELS),
        "directory_name_encryption" to LocalizedOptionResources(R.string.rc_crypt_opt_dir_encryption_title, R.string.rc_crypt_opt_dir_encryption_help, checkboxLabelRes = R.string.rc_crypt_opt_dir_encryption_checkbox),
        "password2" to LocalizedOptionResources(R.string.rc_crypt_opt_password2_title, R.string.rc_crypt_opt_password2_help, hintRes = R.string.rc_crypt_opt_password2_hint),
        "filename_encoding" to LocalizedOptionResources(R.string.rc_crypt_opt_filename_encoding_title, R.string.rc_crypt_opt_filename_encoding_help, hintRes = R.string.rc_crypt_opt_filename_encoding_hint),
        "no_data_encryption" to LocalizedOptionResources(R.string.rc_crypt_opt_no_data_encryption_title, R.string.rc_crypt_opt_no_data_encryption_help, checkboxLabelRes = R.string.rc_crypt_opt_no_data_encryption_checkbox),
        "pass_bad_blocks" to LocalizedOptionResources(R.string.rc_crypt_opt_pass_bad_blocks_title, R.string.rc_crypt_opt_pass_bad_blocks_help, checkboxLabelRes = R.string.rc_crypt_opt_pass_bad_blocks_checkbox),
        "strict_names" to LocalizedOptionResources(R.string.rc_crypt_opt_strict_names_title, R.string.rc_crypt_opt_strict_names_help, checkboxLabelRes = R.string.rc_crypt_opt_strict_names_checkbox),
        "suffix" to LocalizedOptionResources(R.string.rc_crypt_opt_suffix_title, R.string.rc_crypt_opt_suffix_help, hintRes = R.string.rc_crypt_opt_suffix_hint)
    )

    private val UNION_OPTIONS = mapOf(
        "upstreams" to LocalizedOptionResources(R.string.rc_union_opt_upstreams_title, R.string.rc_union_opt_upstreams_help, hintRes = R.string.rc_union_opt_upstreams_hint),
        "action_policy" to LocalizedOptionResources(R.string.rc_union_opt_action_policy_title, R.string.rc_union_opt_action_policy_help, hintRes = R.string.rc_union_opt_action_policy_hint),
        "create_policy" to LocalizedOptionResources(R.string.rc_union_opt_create_policy_title, R.string.rc_union_opt_create_policy_help, hintRes = R.string.rc_union_opt_create_policy_hint),
        "search_policy" to LocalizedOptionResources(R.string.rc_union_opt_search_policy_title, R.string.rc_union_opt_search_policy_help, hintRes = R.string.rc_union_opt_search_policy_hint),
        "cache_time" to LocalizedOptionResources(R.string.rc_union_opt_cache_time_title, R.string.rc_union_opt_cache_time_help, hintRes = R.string.rc_union_opt_cache_time_hint),
        "min_free_space" to LocalizedOptionResources(R.string.rc_union_opt_min_free_space_title, R.string.rc_union_opt_min_free_space_help)
    )

    private val LOCAL_OPTIONS = mapOf(
        "nounc" to LocalizedOptionResources(R.string.rc_local_opt_nounc_title, R.string.rc_local_opt_nounc_help, checkboxLabelRes = R.string.rc_local_opt_nounc_checkbox),
        "copy_links" to LocalizedOptionResources(R.string.rc_local_opt_copy_links_title, R.string.rc_local_opt_copy_links_help, checkboxLabelRes = R.string.rc_local_opt_copy_links_checkbox),
        "links" to LocalizedOptionResources(R.string.rc_local_opt_links_title, R.string.rc_local_opt_links_help, checkboxLabelRes = R.string.rc_local_opt_links_checkbox),
        "skip_links" to LocalizedOptionResources(R.string.rc_local_opt_skip_links_title, R.string.rc_local_opt_skip_links_help, checkboxLabelRes = R.string.rc_local_opt_skip_links_checkbox),
        "zero_size_links" to LocalizedOptionResources(R.string.rc_local_opt_zero_size_links_title, R.string.rc_local_opt_zero_size_links_help, checkboxLabelRes = R.string.rc_local_opt_zero_size_links_checkbox),
        "unicode_normalization" to LocalizedOptionResources(R.string.rc_local_opt_unicode_norm_title, R.string.rc_local_opt_unicode_norm_help, checkboxLabelRes = R.string.rc_local_opt_unicode_norm_checkbox),
        "one_file_system" to LocalizedOptionResources(R.string.rc_local_opt_one_file_system_title, R.string.rc_local_opt_one_file_system_help, checkboxLabelRes = R.string.rc_local_opt_one_file_system_checkbox),
        "case_sensitive" to LocalizedOptionResources(R.string.rc_local_opt_case_sensitive_title, R.string.rc_local_opt_case_sensitive_help, checkboxLabelRes = R.string.rc_local_opt_case_sensitive_checkbox),
        "case_insensitive" to LocalizedOptionResources(R.string.rc_local_opt_case_insensitive_title, R.string.rc_local_opt_case_insensitive_help, checkboxLabelRes = R.string.rc_local_opt_case_insensitive_checkbox),
        "no_preallocate" to LocalizedOptionResources(R.string.rc_local_opt_no_preallocate_title, R.string.rc_local_opt_no_preallocate_help, checkboxLabelRes = R.string.rc_local_opt_no_preallocate_checkbox),
        "no_sparse" to LocalizedOptionResources(R.string.rc_local_opt_no_sparse_title, R.string.rc_local_opt_no_sparse_help, checkboxLabelRes = R.string.rc_local_opt_no_sparse_checkbox),
        "no_set_modtime" to LocalizedOptionResources(R.string.rc_local_opt_no_set_modtime_title, R.string.rc_local_opt_no_set_modtime_help, checkboxLabelRes = R.string.rc_local_opt_no_set_modtime_checkbox),
        "no_check_updated" to LocalizedOptionResources(R.string.rc_local_opt_no_check_updated_title, R.string.rc_local_opt_no_check_updated_help, checkboxLabelRes = R.string.rc_local_opt_no_check_updated_checkbox),
        "no_clone" to LocalizedOptionResources(R.string.rc_local_opt_no_clone_title, R.string.rc_local_opt_no_clone_help, checkboxLabelRes = R.string.rc_local_opt_no_clone_checkbox),
        "time_type" to LocalizedOptionResources(R.string.rc_local_opt_time_type_title, R.string.rc_local_opt_time_type_help, hintRes = R.string.rc_local_opt_time_type_hint)
    )

    internal val PROVIDER_OPTION_RESOURCES: Map<String, Map<String, LocalizedOptionResources>> = mapOf(
        "webdav" to WEBDAV_OPTIONS,
        "openlist" to OPENLIST_OPTIONS,
        "onedrive" to ONEDRIVE_OPTIONS,
        "drive" to DRIVE_OPTIONS,
        "google photos" to GOOGLE_PHOTOS_OPTIONS,
        "dropbox" to DROPBOX_OPTIONS,
        "s3" to S3_OPTIONS,
        "ftp" to FTP_OPTIONS,
        "sftp" to SFTP_OPTIONS,
        "http" to HTTP_OPTIONS,
        "pikpak" to PIKPAK_OPTIONS,
        "iclouddrive" to ICLOUD_OPTIONS,
        "mega" to MEGA_OPTIONS,
        "box" to BOX_OPTIONS,
        "pcloud" to PCLOUD_OPTIONS,
        "yandex" to YANDEX_OPTIONS,
        "b2" to B2_OPTIONS,
        "seafile" to SEAFILE_OPTIONS,
        "protondrive" to PROTON_OPTIONS,
        "azureblob" to AZURE_OPTIONS,
        "crypt" to CRYPT_OPTIONS,
        "union" to UNION_OPTIONS,
        "local" to LOCAL_OPTIONS
    )

    private val CLOSED_ENUM_OPTIONS: Map<String, Set<String>> = mapOf(
        "webdav" to setOf("vendor"),
        "onedrive" to setOf("region", "drive_type", "link_scope", "link_type", "hash_type"),
        "crypt" to setOf("filename_encryption", "filename_encoding"),
        "box" to setOf("box_sub_type"),
        "s3" to setOf("provider")
    )

    fun isExclusiveExampleOption(providerName: String?, option: ProviderOption): Boolean {
        if (option.exclusive) {
            return true
        }
        val key = providerName?.lowercase(Locale.ROOT) ?: return false
        return CLOSED_ENUM_OPTIONS[key]?.contains(option.name) == true
    }

    fun formatSizeSuffixValue(numberText: String, suffixText: String): String {
        val trimmedNum = numberText.trim()
        if (trimmedNum.isEmpty()) {
            return ""
        }
        return trimmedNum + suffixText.trim()
    }

    fun getProviderDescription(context: Context, provider: Provider): String {
        val descRes = PROVIDER_DESCRIPTIONS[provider.name.lowercase(Locale.ROOT)] ?: 0
        return if (descRes != 0) context.getString(descRes) else provider.description
    }

    fun matchesProviderSearchFilter(context: Context, filter: String, provider: Provider): Boolean {
        if (filter.isBlank()) {
            return true
        }
        val localizedDesc = getProviderDescription(context, provider)
        return provider.name.contains(filter, ignoreCase = true) ||
            provider.getNameCapitalized().contains(filter, ignoreCase = true) ||
            provider.description.contains(filter, ignoreCase = true) ||
            localizedDesc.contains(filter, ignoreCase = true)
    }

    fun getOptionResources(providerName: String?, optionName: String): LocalizedOptionResources? {
        if (providerName.isNullOrBlank()) {
            return null
        }
        val providerKey = providerName.lowercase(Locale.ROOT)
        return PROVIDER_OPTION_RESOURCES[providerKey]?.get(optionName)
            ?: COMMON_OPTION_RESOURCES[optionName]
    }

    fun getTitle(context: Context, providerName: String?, option: ProviderOption): String {
        val titleRes = getOptionResources(providerName, option.name)?.titleRes ?: 0
        return if (titleRes != 0) context.getString(titleRes) else option.getNameCapitalized()
    }

    fun getHelp(context: Context, providerName: String?, option: ProviderOption): String {
        val helpRes = getOptionResources(providerName, option.name)?.helpRes ?: 0
        return if (helpRes != 0) context.getString(helpRes) else option.help
    }

    fun getHint(context: Context, providerName: String?, option: ProviderOption): String {
        val hintRes = getOptionResources(providerName, option.name)?.hintRes ?: 0
        return if (hintRes != 0) context.getString(hintRes) else option.name
    }

    fun getCheckboxLabel(context: Context, providerName: String?, option: ProviderOption): String {
        val labelRes = getOptionResources(providerName, option.name)?.checkboxLabelRes ?: 0
        return if (labelRes != 0) context.getString(labelRes) else option.name
    }

    fun getExampleLabel(
        context: Context,
        providerName: String?,
        optionName: String,
        example: OptionExampleItem
    ): String {
        val labelRes = getOptionResources(providerName, optionName)
            ?.exampleLabelRes
            ?.get(example.Value)
            ?: 0
        return if (labelRes != 0) context.getString(labelRes) else example.Value
    }

    fun buildExampleLabelMaps(
        examples: List<OptionExampleItem>,
        labelResolver: (OptionExampleItem) -> String
    ): Pair<Map<String, String>, Map<String, String>> {
        val rawToDisplay = LinkedHashMap<String, String>()
        val displayToRaw = LinkedHashMap<String, String>()
        for (example in examples) {
            val display = labelResolver(example)
            rawToDisplay[example.Value] = display
            if (!displayToRaw.containsKey(display)) {
                displayToRaw[display] = example.Value
            }
        }
        return rawToDisplay to displayToRaw
    }

    fun matchesSearchFilter(
        filter: String,
        option: ProviderOption,
        localizedTitle: String,
        localizedHelp: String
    ): Boolean {
        if (filter.isBlank()) {
            return true
        }
        return option.name.contains(filter, ignoreCase = true) ||
            option.help.contains(filter, ignoreCase = true) ||
            localizedTitle.contains(filter, ignoreCase = true) ||
            localizedHelp.contains(filter, ignoreCase = true)
    }
}
