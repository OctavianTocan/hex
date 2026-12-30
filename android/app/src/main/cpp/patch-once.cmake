# Applies FILE in the folder IN with PATCH, unless it is applied already: when a patch is added, the source that an earlier
# build unpacked still has the others. -f, because with -t patch would turn an unfitting -R around and say that it fits.
execute_process(COMMAND ${PATCH} -p1 -R -f -F0 --dry-run -d ${IN} -i ${FILE} RESULT_VARIABLE missing OUTPUT_QUIET ERROR_QUIET)
if(missing)
    execute_process(COMMAND ${PATCH} -p1 -N -t -F0 -d ${IN} -i ${FILE} RESULT_VARIABLE failed)
    if(failed)
        message(FATAL_ERROR "${FILE} doesn't fit")
    endif()
endif()
